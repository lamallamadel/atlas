package com.example.backend.service;

import com.example.backend.dto.BulkOperationResponse;
import com.example.backend.dto.DossierBulkAssignRequest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.DossierLeadPatchRequest;
import com.example.backend.dto.DossierMapper;
import com.example.backend.dto.DossierResponse;
import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.dto.DossierTransitionsResponse;
import com.example.backend.dto.PartiePrenanteCreateRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.observability.MetricsService;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.LeadSources;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DossierService {

    private final DossierRepository dossierRepository;
    private final ActivityRepository activityRepository;
    private final DossierMapper dossierMapper;
    private final AnnonceRepository annonceRepository;
    private final DossierStatusTransitionService transitionService;
    @Nullable private final SearchService searchService;
    private final MetricsService metricsService;
    private final WorkflowValidationService workflowValidationService;
    private final PartiePrenanteService partiePrenanteService;
    private final jakarta.persistence.EntityManager entityManager;
    private final DossierStatusCodeValidationService statusCodeValidationService;
    private final com.example.backend.brain.BrainClientService brainClientService;
    private final LocaleDetectionService localeDetectionService;

    public static final String LOSS_REASON_REQUIRED =
            "Indiquez pourquoi le dossier est perdu (lossReason).";

    public static final String SALE_DETAILS_REQUIRED =
            "Indiquez le prix final et la date de conclusion : « Gagné » se fait depuis la page du"
                    + " dossier (API : POST /api/v1/dossiers/{id}/sale).";

    public DossierService(
            DossierRepository dossierRepository,
            ActivityRepository activityRepository,
            DossierMapper dossierMapper,
            AnnonceRepository annonceRepository,
            DossierStatusTransitionService transitionService,
            @Autowired(required = false) @Nullable SearchService searchService,
            MetricsService metricsService,
            WorkflowValidationService workflowValidationService,
            PartiePrenanteService partiePrenanteService,
            jakarta.persistence.EntityManager entityManager,
            DossierStatusCodeValidationService statusCodeValidationService,
            @Autowired(required = false) @Nullable
                    com.example.backend.brain.BrainClientService brainClientService,
            LocaleDetectionService localeDetectionService) {
        this.dossierRepository = dossierRepository;
        this.activityRepository = activityRepository;
        this.dossierMapper = dossierMapper;
        this.annonceRepository = annonceRepository;
        this.transitionService = transitionService;
        this.searchService = searchService;
        this.metricsService = metricsService;
        this.workflowValidationService = workflowValidationService;
        this.partiePrenanteService = partiePrenanteService;
        this.entityManager = entityManager;
        this.statusCodeValidationService = statusCodeValidationService;
        this.brainClientService = brainClientService;
        this.localeDetectionService = localeDetectionService;
    }

    /** Demandes de démo de la vitrine (SF-04) : prospects de l'équipe Atlas. */
    static final String B2B_DEMO_CASE_TYPE = "CRM_LEAD_B2B_DEMO";

    /** Organisation de l'équipe Atlas, seule à créer et lire des demandes de démo. */
    @org.springframework.beans.factory.annotation.Value("${atlas.portal.platform-org-id:ORG-001}")
    private String platformOrgId = "ORG-001";

    /**
     * Une agence cliente ne crée ni ne lit de demande de démo, quel que soit le rôle : 403. Le menu
     * « Demandes de démo » de l'espace pro reste donc caché hors de l'organisation de l'équipe
     * Atlas.
     */
    private void requirePlatformForDemoRequests(String caseType, String orgId) {
        if (caseType != null
                && B2B_DEMO_CASE_TYPE.equals(caseType.trim())
                && !platformOrgId.equals(orgId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "DEMO_REQUESTS_PLATFORM_ONLY: les demandes de démo sont réservées à l'équipe"
                            + " Atlas.");
        }
    }

    private com.example.backend.deals.DealConversionService deals;

    /** Personnes et affaires de l'ADR 0015 ; absent des tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeals(com.example.backend.deals.DealConversionService deals) {
        this.deals = deals;
    }

    @Transactional
    public DossierResponse create(DossierCreateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        if (request.getAnnonceId() != null) {
            Annonce annonce =
                    annonceRepository
                            .findById(request.getAnnonceId())
                            .orElseThrow(
                                    () ->
                                            new EntityNotFoundException(
                                                    "Annonce not found with id: "
                                                            + request.getAnnonceId()));

            if (!orgId.equals(annonce.getOrgId())) {
                throw new EntityNotFoundException(
                        "Annonce not found with id: " + request.getAnnonceId());
            }

            if (annonce.getStatus() == AnnonceStatus.ARCHIVED) {
                throw new IllegalArgumentException("Cannot create dossier with ARCHIVED annonce");
            }
            if (annonce.getStatus() == AnnonceStatus.DRAFT) {
                throw new IllegalArgumentException("Cannot create dossier with DRAFT annonce");
            }
        }

        Dossier dossier = dossierMapper.toEntityWithoutParties(request);
        dossier.setOrgId(orgId);
        requirePlatformForDemoRequests(dossier.getCaseType(), orgId);
        // Créé par un utilisateur : le dossier lui revient. Créé par le système (portail, vitrine)
        // :
        // il reste à attribuer.
        DossierAssignmentService.assignToCreator(dossier);

        if (dossier.getCaseType() != null && !dossier.getCaseType().isBlank()) {
            statusCodeValidationService.validateCaseType(dossier.getCaseType());
        }
        applyInitialState(dossier);
        if (dossier.getCaseType() != null && !dossier.getCaseType().isBlank()) {
            statusCodeValidationService.validateStatusCodeForCaseType(
                    dossier.getCaseType(), dossier.getStatusCode());
        }

        if (dossier.getLocale() == null || dossier.getLocale().trim().isEmpty()) {
            String detectedLocale =
                    localeDetectionService.detectLocaleFromPhone(dossier.getLeadPhone());
            dossier.setLocale(detectedLocale);
        }

        LocalDateTime now = LocalDateTime.now();
        dossier.setCreatedAt(now);
        dossier.setUpdatedAt(now);

        Dossier saved = dossierRepository.save(dossier);

        if (request.getInitialParty() != null) {
            PartiePrenanteCreateRequest partyRequest = new PartiePrenanteCreateRequest();
            partyRequest.setDossierId(saved.getId());
            partyRequest.setRole(
                    request.getInitialParty().getRole() != null
                            ? request.getInitialParty().getRole().name()
                            : null);
            partyRequest.setName(request.getInitialParty().getName());
            partyRequest.setFirstName(request.getInitialParty().getFirstName());
            partyRequest.setLastName(request.getInitialParty().getLastName());
            partyRequest.setEmail(request.getInitialParty().getEmail());
            partyRequest.setPhone(request.getInitialParty().getPhone());
            partyRequest.setAddress(request.getInitialParty().getAddress());
            partyRequest.setMeta(request.getInitialParty().getMeta());

            partiePrenanteService.create(partyRequest);

            entityManager.flush();
            entityManager.clear();

            final Long savedId = saved.getId();
            saved =
                    dossierRepository
                            .findByIdWithParties(savedId)
                            .orElseThrow(
                                    () ->
                                            new EntityNotFoundException(
                                                    "Dossier not found with id: " + savedId));
        }

        if (saved.getSource() != null) {
            metricsService.incrementDossierCreated(saved.getSource().getValue());
        }

        // Code réel du workflow (B2B_NEW, CRM_MANDATE_PENDING…), pas celui déduit de l'enum.
        transitionService.recordTransition(
                saved,
                null,
                saved.getStatus(),
                null,
                saved.getStatusCode(),
                com.example.backend.util.CurrentUser.id().orElse(null),
                "Initial dossier creation");

        if (searchService != null) {
            searchService.indexDossier(saved);
        }

        return dossierMapper.toResponse(saved);
    }

    // Pas de cache pour un agent restreint : le dossier d'un collègue ne doit pas lui être servi,
    // ni le sien remis en cache sous la clé de l'agence.
    @Cacheable(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()",
            condition = "!T(com.example.backend.security.DossierScope).isRestricted()")
    @Transactional(readOnly = true)
    public DossierResponse getById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findByIdWithRelations(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }

        return dossierMapper.toResponse(dossier);
    }

    /** Motif LIKE « contient », en minuscules, caractères spéciaux échappés. */
    static String containsPattern(String raw) {
        return "%"
                + raw.trim()
                        .toLowerCase(java.util.Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_")
                + "%";
    }

    @Transactional(readOnly = true)
    public Page<DossierResponse> list(
            DossierStatus status, String leadPhone, Long annonceId, Pageable pageable) {
        return list(status, leadPhone, annonceId, null, null, pageable);
    }

    /**
     * Liste filtrée. {@code leadSource} : contient, sans tenir compte de la casse ; {@code q} :
     * recherche dans le nom ou le téléphone du prospect (contient, sans tenir compte de la casse).
     */
    @Transactional(readOnly = true)
    public Page<DossierResponse> list(
            DossierStatus status,
            String leadPhone,
            Long annonceId,
            String leadSource,
            String q,
            Pageable pageable) {
        return list(status, leadPhone, annonceId, leadSource, q, null, pageable);
    }

    /**
     * Comme {@link #list(DossierStatus, String, Long, String, String, Pageable)}, avec l'agent :
     * {@code me} (l'utilisateur connecté), {@code unassigned} (à attribuer) ou un identifiant.
     */
    @Transactional(readOnly = true)
    public Page<DossierResponse> list(
            DossierStatus status,
            String leadPhone,
            Long annonceId,
            String leadSource,
            String q,
            String assignee,
            Pageable pageable) {
        return list(status, leadPhone, annonceId, leadSource, q, assignee, null, pageable);
    }

    /** Comme ci-dessus, limité à un type de dossier (ex. {@code CRM_LEAD_B2B_DEMO}). */
    @Transactional(readOnly = true)
    public Page<DossierResponse> list(
            DossierStatus status,
            String leadPhone,
            Long annonceId,
            String leadSource,
            String q,
            String assignee,
            String caseType,
            Pageable pageable) {
        return list(
                status, null, leadPhone, annonceId, leadSource, q, assignee, caseType, pageable);
    }

    /**
     * Comme ci-dessus, avec l'étape exacte ({@code statusCode}, SF-03 EX-CRM-050) : {@code status}
     * ne connaît que six états, où plusieurs étapes d'un mandat se confondent.
     */
    @Transactional(readOnly = true)
    public Page<DossierResponse> list(
            DossierStatus status,
            String statusCode,
            String leadPhone,
            Long annonceId,
            String leadSource,
            String q,
            String assignee,
            String caseType,
            Pageable pageable) {
        Specification<Dossier> spec = scope(leadPhone, annonceId, leadSource, q, assignee);
        spec = spec.and(ofType(caseType));

        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }

        if (statusCode != null && !statusCode.isBlank()) {
            String code = DossierStatusCodes.normalize(statusCode.trim());
            spec = spec.and((root, query, cb) -> cb.equal(root.get("statusCode"), code));
        }

        Page<Dossier> dossiers = dossierRepository.findAll(spec, pageable);
        return dossiers.map(dossierMapper::toResponse);
    }

    /** Un seul type de dossier ; les demandes de démo restent réservées à l'équipe Atlas. */
    Specification<Dossier> ofType(String caseType) {
        if (caseType == null || caseType.isBlank()) {
            return (root, query, cb) -> cb.conjunction();
        }
        requirePlatformForDemoRequests(caseType, TenantContext.getOrgId());
        String type = caseType.trim();
        return (root, query, cb) -> cb.equal(root.get("caseType"), type);
    }

    /**
     * Filtres de la liste hors type et étape : agent, téléphone, annonce, source, recherche. Les
     * compteurs de la liste (SF-03 EX-CRM-049) comptent sur ce même périmètre.
     */
    Specification<Dossier> scope(
            String leadPhone, Long annonceId, String leadSource, String q, String assignee) {
        Specification<Dossier> spec =
                (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();

        if (assignee != null && !assignee.isBlank()) {
            if ("unassigned".equalsIgnoreCase(assignee)) {
                spec = spec.and((root, query, cb) -> cb.isNull(root.get("assignedTo")));
            } else {
                String who =
                        "me".equalsIgnoreCase(assignee)
                                ? com.example.backend.util.CurrentUser.id().orElse("")
                                : assignee;
                spec = spec.and((root, query, cb) -> cb.equal(root.get("assignedTo"), who));
            }
        }

        if (leadPhone != null && !leadPhone.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("leadPhone"), leadPhone));
        }

        if (annonceId != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("annonceId"), annonceId));
        }

        if (leadSource != null && !leadSource.isBlank()) {
            String source = containsPattern(leadSource);
            List<String> spellings = LeadSources.spellings(leadSource);
            spec =
                    spec.and(
                            (root, query, cb) -> {
                                var column = cb.lower(root.<String>get("leadSource"));
                                var contains = cb.like(column, source, '\\');
                                return spellings.isEmpty()
                                        ? contains
                                        : cb.or(contains, column.in(spellings));
                            });
        }

        if (q != null && !q.isBlank()) {
            String like = containsPattern(q);
            // Un numéro tapé 06… est enregistré +212… (SF-31, R-QDD-01).
            String phone = containsPattern(com.example.backend.owner.PhoneNumbers.searchForm(q));
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.or(
                                            cb.like(cb.lower(root.get("leadName")), like, '\\'),
                                            cb.like(root.get("leadPhone"), like, '\\'),
                                            cb.like(root.get("leadPhone"), phone, '\\')));
        }

        return spec;
    }

    @CacheEvict(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public DossierResponse patchStatus(Long id, DossierStatusPatchRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }

        // Les raisons de clôture sont posées avant la validation : un workflow peut les exiger.
        if (request.getLossReason() != null) {
            dossier.setLossReason(request.getLossReason());
        }
        if (request.getWonReason() != null) {
            dossier.setWonReason(request.getWonReason());
        }

        String targetCode =
                request.getStatusCode() != null && !request.getStatusCode().isBlank()
                        ? DossierStatusCodes.normalize(request.getStatusCode())
                        : DossierStatusCodes.toCode(request.getStatus());
        if (targetCode == null) {
            throw new IllegalArgumentException("STATUS_REQUIRED: indiquez statusCode (ou status).");
        }

        Dossier updated =
                applyTransition(dossier, targetCode, request.getUserId(), request.getReason());

        if (searchService != null) {
            searchService.indexDossier(updated);
        }

        return dossierMapper.toResponse(updated);
    }

    /**
     * Changement de statut (ADR 0004, phase B) : validé par le workflow du type de dossier, écrit
     * dans {@code status_code} ; l'enum {@code status} en est la projection, pour les écrans et
     * rapports qui le lisent encore.
     */
    /**
     * « Gagné » d'un acheteur ou d'un locataire demande le prix et la date : il passe par {@code
     * POST /dossiers/{id}/sale}. À appeler par toute entrée qui reçoit un statut choisi par un
     * membre ; un passage impossible garde son refus habituel. « Perdu » demande sa raison quand
     * l'agence en propose, comme à l'écran.
     */
    @Transactional(readOnly = true)
    public void refuseWonWithoutSale(Long id, DossierStatusPatchRequest request) {
        refuseWonWithoutSale(
                id,
                request.getStatusCode() != null && !request.getStatusCode().isBlank()
                        ? DossierStatusCodes.normalize(request.getStatusCode())
                        : DossierStatusCodes.toCode(request.getStatus()));
        if (request.getLossReason() == null || request.getLossReason().isBlank()) {
            refuseLostWithoutReason(
                    id,
                    request.getStatusCode() != null && !request.getStatusCode().isBlank()
                            ? DossierStatusCodes.normalize(request.getStatusCode())
                            : DossierStatusCodes.toCode(request.getStatus()));
        }
    }

    private void refuseLostWithoutReason(Long id, String target) {
        if (target == null) {
            return;
        }
        boolean reasonExpected =
                transitions(id).transitions().stream()
                        .filter(o -> target.equals(o.statusCode()))
                        .anyMatch(
                                o ->
                                        "LOST".equals(String.valueOf(o.stage()))
                                                && !o.reasons().isEmpty());
        if (reasonExpected) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, LOSS_REASON_REQUIRED);
        }
    }

    private void refuseWonWithoutSale(Long id, String targetCode) {
        if (!DossierStatusCodes.CRM_CLOSED_WON.equals(targetCode)) {
            return;
        }
        DossierTransitionsResponse moves = transitions(id);
        if (com.example.backend.workflow.DossierWorkflowCatalog.concludesWithPrice(moves.caseType())
                && moves.transitions().stream().anyMatch(o -> targetCode.equals(o.statusCode()))) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, SALE_DETAILS_REQUIRED);
        }
    }

    private Dossier applyTransition(
            Dossier dossier, String targetCode, String requestedUserId, String reason) {
        // L'auteur est l'utilisateur connecté, jamais celui qu'annonce le corps de la requête ;
        // la valeur transmise ne sert qu'aux traitements sans utilisateur (tâches du système).
        String userId = com.example.backend.util.CurrentUser.id().orElse(requestedUserId);
        DossierStatus fromStatus = dossier.getStatus();
        String fromCode = currentCode(dossier);

        // Pipeline historique : mêmes règles que le workflow système, gardées pour leurs messages.
        if (DossierStatusCodes.toEnum(fromCode).isPresent()
                && DossierStatusCodes.toEnum(targetCode).isPresent()
                && isSystemWorkflow(dossier)) {
            transitionService.validateTransition(
                    fromStatus, DossierStatusCodes.toEnum(targetCode).get());
        }

        DossierWorkflow workflow =
                workflowValidationService.validateAndRecordTransition(
                        dossier, fromCode, targetCode, userId, reason);
        statusCodeValidationService.validateStatusCodeForCaseType(
                dossier.getCaseType(), targetCode);
        validateLossReason(dossier, workflow, targetCode);

        DossierStatus projected =
                DossierStatusCodes.project(targetCode, workflow.state(targetCode).orElse(null));
        dossier.setStatus(projected);
        dossier.setStatusCode(targetCode);
        dossier.setUpdatedAt(LocalDateTime.now());
        Dossier saved = dossierRepository.save(dossier);

        transitionService.recordTransition(
                saved, fromStatus, projected, fromCode, targetCode, userId, reason);
        return saved;
    }

    private List<DossierStatusCodeValidationService.Option> lossReasons(String caseType) {
        return statusCodeValidationService.options(
                DossierWorkflowCatalog.lossReasonCategory(
                        DossierStatusCodes.effectiveCaseType(caseType)));
    }

    /**
     * Une raison de perte exigée par l'état cible doit appartenir au référentiel du type de dossier
     * (ex. {@code B2B_LOST_*} pour une démo B2B).
     */
    private void validateLossReason(Dossier dossier, DossierWorkflow workflow, String targetCode) {
        boolean lost =
                workflow.state(targetCode)
                        .map(
                                st ->
                                        st.requires().contains("lossReason")
                                                || st.stage() == DossierWorkflow.Stage.LOST)
                        .orElse(false);
        String reason = dossier.getLossReason();
        if (!lost || reason == null || reason.isBlank()) {
            return;
        }
        List<DossierStatusCodeValidationService.Option> allowed =
                lossReasons(dossier.getCaseType());
        if (!allowed.isEmpty() && allowed.stream().noneMatch(o -> o.code().equals(reason))) {
            throw new IllegalArgumentException(
                    "INVALID_LOSS_REASON: raison de perte inconnue pour ce type de dossier : "
                            + reason);
        }
    }

    private boolean isSystemWorkflow(Dossier dossier) {
        return workflowValidationService
                .workflowOf(dossier.getCaseType())
                .map(w -> DossierWorkflow.SOURCE_SYSTEM.equals(w.source()))
                .orElse(true);
    }

    private static String currentCode(Dossier dossier) {
        String code = DossierStatusCodes.normalize(dossier.getStatusCode());
        return code == null || code.isBlank()
                ? DossierStatusCodes.toCode(dossier.getStatus())
                : code;
    }

    /**
     * Statut courant et transitions possibles depuis celui-ci (ADR 0004) : l'écran n'affiche que
     * ces actions. Les transitions réservées à d'autres rôles sont omises.
     */
    @Transactional(readOnly = true)
    public DossierTransitionsResponse transitions(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        Dossier dossier =
                dossierRepository
                        .findById(id)
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        String current = currentCode(dossier);
        Optional<DossierWorkflow> workflow = workflowValidationService.workflowOf(caseType);

        List<DossierTransitionsResponse.Option> options = new ArrayList<>();
        Optional<DossierWorkflow.State> currentState = workflow.flatMap(w -> w.state(current));
        if (workflow.isPresent()) {
            DossierWorkflow w = workflow.get();
            for (String target : w.targetsFrom(current)) {
                DossierWorkflow.Transition rule = w.transition(current, target).orElseThrow();
                if (!WorkflowValidationService.isAllowedForCurrentUser(rule)) {
                    continue;
                }
                Optional<DossierWorkflow.State> state = w.state(target);
                Set<String> requires = new LinkedHashSet<>(rule.requiredFields());
                state.ifPresent(st -> requires.addAll(st.requires()));
                // Raisons proposées pour toute clôture perdue (exigées seulement si le workflow
                // le dit) : l'écran les demande, les « gagnés et perdus » les comptent.
                boolean lost =
                        requires.contains("lossReason")
                                || state.map(st -> st.stage() == DossierWorkflow.Stage.LOST)
                                        .orElse(false);
                List<DossierTransitionsResponse.Reason> reasons =
                        lost
                                ? lossReasons(caseType).stream()
                                        .map(
                                                o ->
                                                        new DossierTransitionsResponse.Reason(
                                                                o.code(), o.label()))
                                        .toList()
                                : List.of();
                options.add(
                        new DossierTransitionsResponse.Option(
                                target,
                                statusCodeValidationService.label("CASE_STATUS", target),
                                state.map(st -> st.stage().name()).orElse(null),
                                List.copyOf(requires),
                                reasons,
                                needsApproval(w, current, target)));
            }
        }
        Set<String> reached = reachedCodes(dossier, current);
        return new DossierTransitionsResponse(
                caseType,
                current,
                statusCodeValidationService.label("CASE_STATUS", current),
                currentState.map(st -> st.stage().name()).orElse(null),
                options,
                workflow.map(DossierWorkflow::states).orElse(List.of()).stream()
                        .filter(st -> st.stage() != DossierWorkflow.Stage.LOST)
                        .map(
                                st ->
                                        new DossierTransitionsResponse.Step(
                                                st.code(),
                                                statusCodeValidationService.label(
                                                        "CASE_STATUS", st.code()),
                                                st.stage().name(),
                                                reached.isEmpty() || reached.contains(st.code())))
                        .toList());
    }

    /** Statuts par lesquels le dossier est passé ; vide quand son historique ne le dit pas. */
    private Set<String> reachedCodes(Dossier dossier, String current) {
        Set<String> codes = new HashSet<>();
        for (DossierStatusHistory h : transitionService.historyOf(dossier)) {
            if (h.getToCode() == null) {
                return Set.of();
            }
            codes.add(h.getToCode());
            if (h.getFromCode() != null) {
                codes.add(h.getFromCode());
            }
        }
        if (!codes.isEmpty()) {
            codes.add(current);
        }
        return codes;
    }

    /** Action groupée : un passage soumis à validation se demande dossier par dossier. */
    private void refuseWithoutApproval(Dossier dossier, String targetCode) {
        String caseType = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        boolean waits =
                workflowValidationService
                        .workflowOf(caseType)
                        .map(w -> needsApproval(w, currentCode(dossier), targetCode))
                        .orElse(false);
        if (waits) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Ce passage demande la validation d'un manager : demandez-le depuis la page du"
                            + " dossier.");
        }
    }

    /** Le passage attendra la validation d'un manager (l'utilisateur n'en est pas un). */
    private static boolean needsApproval(DossierWorkflow w, String from, String to) {
        if (com.example.backend.security.AccessPolicy.isManagerOrAdmin()) {
            return false;
        }
        return WorkflowValidationService.requiresApproval(w, from, to);
    }

    /**
     * Un dossier démarre dans l'état initial du workflow de son type quand son statut n'en fait pas
     * partie (ex. {@code B2B_NEW} pour une demande de démo, au lieu de {@code CRM_NEW}).
     */
    private void applyInitialState(Dossier dossier) {
        workflowValidationService
                .workflowOf(dossier.getCaseType())
                .filter(w -> w.initialState() != null)
                .filter(w -> !w.hasState(currentCode(dossier)))
                .ifPresent(
                        w -> {
                            String initial = w.initialState();
                            dossier.setStatus(
                                    DossierStatusCodes.project(
                                            initial, w.state(initial).orElse(null)));
                            dossier.setStatusCode(initial);
                        });
    }

    @CacheEvict(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public DossierResponse patchLead(Long id, DossierLeadPatchRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }

        String oldName = dossier.getLeadName();
        String oldPhone = dossier.getLeadPhone();
        dossier.setLeadName(request.getLeadName());
        dossier.setLeadPhone(request.getLeadPhone());
        dossier.setUpdatedAt(LocalDateTime.now());
        Dossier updated = dossierRepository.save(dossier);
        if (deals != null) {
            deals.identityChanged(updated, oldName, oldPhone);
        }
        if (searchService != null) {
            searchService.indexDossier(updated);
        }
        return dossierMapper.toResponse(updated);
    }

    /** Notes libres du dossier ; un texte vide les efface. */
    @Transactional
    public DossierResponse updateNotes(Long id, String notes) {
        String orgId = TenantContext.getOrgId();
        Dossier dossier =
                dossierRepository
                        .findById(id)
                        .filter(d -> d.getOrgId().equals(orgId))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));
        dossier.setNotes(notes == null || notes.isBlank() ? null : notes.strip());
        dossier.setUpdatedAt(LocalDateTime.now());
        Dossier updated = dossierRepository.save(dossier);
        if (searchService != null) {
            searchService.indexDossier(updated);
        }
        return dossierMapper.toResponse(updated);
    }

    @Transactional(readOnly = true)
    public List<DossierResponse> checkForDuplicates(String phone) {
        return checkForDuplicates(phone, null, null);
    }

    /**
     * Dossiers ouverts (ni gagnés ni perdus) de l'agence courante qui portent ce téléphone, sous
     * n'importe quelle écriture, ou cet e-mail sans majuscules ni espaces, sur le client principal
     * ou une partie prenante (SF-31, EX-QDD-011 et R-QDD-02/03). Le téléphone d'abord, l'e-mail
     * ensuite ; {@code excludeId} retire le dossier dont on part.
     */
    @Transactional(readOnly = true)
    public List<DossierResponse> checkForDuplicates(String phone, String email, Long excludeId) {
        String orgId = TenantContext.getOrgId();
        String p = phone == null || phone.isBlank() ? null : phone.strip();
        String e = email == null || email.isBlank() ? null : email.strip();
        if (orgId == null || (p == null && e == null)) {
            return List.of();
        }
        List<DossierStatus> open = Arrays.asList(DossierStatus.WON, DossierStatus.LOST);
        java.util.Map<Long, Dossier> found = new java.util.LinkedHashMap<>();
        if (p != null) {
            Set<String> phones = com.example.backend.owner.PhoneNumbers.spellings(p);
            dossierRepository
                    .findByAnyLeadPhoneAndOrgIdAndStatusNotIn(phones, orgId, open)
                    .forEach(d -> found.putIfAbsent(d.getId(), d));
            dossierRepository
                    .findByPartiesPhoneAndOrgIdAndStatusNotIn(phones, orgId, open)
                    .forEach(d -> found.putIfAbsent(d.getId(), d));
        }
        if (e != null) {
            dossierRepository
                    .findByLeadEmailAndOrgIdAndStatusNotIn(e, orgId, open)
                    .forEach(d -> found.putIfAbsent(d.getId(), d));
            dossierRepository
                    .findByPartiesEmailAndOrgIdAndStatusNotIn(e, orgId, open)
                    .forEach(d -> found.putIfAbsent(d.getId(), d));
        }
        if (excludeId != null) {
            found.remove(excludeId);
        }
        return found.values().stream().map(dossierMapper::toResponse).collect(Collectors.toList());
    }

    @Transactional
    public BulkOperationResponse bulkAssign(DossierBulkAssignRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        int successCount = 0;
        int failureCount = 0;
        List<BulkOperationResponse.BulkOperationError> errors = new ArrayList<>();

        for (Long id : request.getIds()) {
            try {
                Dossier dossier =
                        dossierRepository
                                .findById(id)
                                .orElseThrow(
                                        () ->
                                                new EntityNotFoundException(
                                                        "Dossier not found with id: " + id));

                if (!orgId.equals(dossier.getOrgId())) {
                    throw new EntityNotFoundException("Dossier not found with id: " + id);
                }

                String targetCode = DossierStatusCodes.toCode(request.getStatus());
                refuseWonWithoutSale(id, targetCode);
                refuseLostWithoutReason(id, targetCode);
                refuseWithoutApproval(dossier, targetCode);
                applyTransition(dossier, targetCode, request.getUserId(), request.getReason());

                successCount++;
            } catch (Exception e) {
                failureCount++;
                String message =
                        e instanceof org.springframework.web.server.ResponseStatusException r
                                ? r.getReason()
                                : e.getMessage();
                errors.add(new BulkOperationResponse.BulkOperationError(id, message));
            }
        }

        return new BulkOperationResponse(successCount, failureCount, errors);
    }

    /** Archive le dossier : il disparaît des écrans avec son contenu, rien n'est effacé. */
    @CacheEvict(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public void delete(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }

        if (dossierRepository.countProofs(id) > 0) {
            throw refused(
                    "DOSSIER_HAS_PROOFS: ce dossier porte une facture d'honoraires, un mandat, un"
                            + " parrainage ou une réservation de lot. Il ne peut pas être archivé.");
        }
        if (dossierRepository.countUpcomingAppointments(id, java.time.LocalDateTime.now()) > 0) {
            throw refused(
                    "DOSSIER_HAS_APPOINTMENTS: ce dossier a un rendez-vous à venir. Annulez-le"
                            + " avant d'archiver le dossier.");
        }

        dossier.archive(TenantContext.getUserId());
        dossierRepository.saveAndFlush(dossier);
        if (searchService != null) {
            searchService.deleteDossierIndex(id);
        }
    }

    private static org.springframework.web.server.ResponseStatusException refused(String reason) {
        return new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT, reason);
    }

    /** Nom, téléphone ou e-mail posés sur le dossier après sa création : la fiche suit. */
    @Transactional
    public void identityChanged(Dossier dossier) {
        if (deals != null) {
            deals.identityChanged(dossier);
        }
    }

    @Transactional(readOnly = true)
    public Dossier findEntityById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Dossier dossier =
                dossierRepository
                        .findByIdWithRelations(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + id);
        }

        return dossier;
    }

    @Transactional(readOnly = true)
    public Page<Dossier> findAll(
            DossierStatus status, String leadPhone, Long annonceId, Pageable pageable) {
        Specification<Dossier> spec =
                (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();

        if (status != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("status"), status));
        }

        if (leadPhone != null && !leadPhone.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("leadPhone"), leadPhone));
        }

        if (annonceId != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("annonceId"), annonceId));
        }

        return dossierRepository.findAll(spec, pageable);
    }
}
