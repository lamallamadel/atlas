package com.example.backend.service;

import com.example.backend.deals.DealConversionService;
import com.example.backend.dto.DossierMapper;
import com.example.backend.dto.DossierResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflowResolver;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Préciser le projet d'un dossier Prospect (SF-03 EX-CRM-057, décision D13) : il devient un dossier
 * d'achat ou de location, à la même étape. Tout autre changement de type est refusé ; un bien
 * confié est toujours un nouveau dossier de mandat (ADR 0015).
 */
@Service
public class DossierCaseTypeService {

    private static final Logger log = LoggerFactory.getLogger(DossierCaseTypeService.class);

    /** Les deux projets qu'un prospect peut avoir : ils partagent son workflow. */
    public static final Map<String, String> TARGETS =
            Map.of("CRM_LEAD_BUY", "Achat", "CRM_LEAD_RENT", "Location");

    private static final Set<DossierStatus> CLOSED = Set.of(DossierStatus.WON, DossierStatus.LOST);

    private final DossierRepository dossierRepository;
    private final DossierMapper dossierMapper;
    private final DossierWorkflowResolver workflows;
    private final DealConversionService deals;
    private final DossierMatchingService matching;
    private final ActivityService activityService;
    @Nullable private final AuditEventService auditEventService;
    @Nullable private final SearchService searchService;

    public DossierCaseTypeService(
            DossierRepository dossierRepository,
            DossierMapper dossierMapper,
            DossierWorkflowResolver workflows,
            DealConversionService deals,
            DossierMatchingService matching,
            ActivityService activityService,
            @Autowired(required = false) @Nullable AuditEventService auditEventService,
            @Autowired(required = false) @Nullable SearchService searchService) {
        this.dossierRepository = dossierRepository;
        this.dossierMapper = dossierMapper;
        this.workflows = workflows;
        this.deals = deals;
        this.matching = matching;
        this.activityService = activityService;
        this.auditEventService = auditEventService;
        this.searchService = searchService;
    }

    @CacheEvict(
            value = "dossier",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public DossierResponse specify(Long id, String target) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        if (target == null || !TARGETS.containsKey(target)) {
            throw new IllegalArgumentException(
                    "Un prospect se précise en Achat ou en Location. Pour un bien confié, créez un"
                            + " dossier de mandat.");
        }
        // Lecture par requête : les filtres de l'entité (agence, « mes dossiers ») s'appliquent.
        Dossier dossier =
                dossierRepository
                        .findByIdWithRelations(id)
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + id));

        String current = DossierStatusCodes.effectiveCaseType(dossier.getCaseType());
        if (current.equals(target)) {
            // Demande rejouée : rien à refaire, pas de seconde ligne dans l'historique.
            return dossierMapper.toResponse(dossier);
        }
        if (!DossierStatusCodes.DEFAULT_CASE_TYPE.equals(current)) {
            throw conflict("Seul un dossier Prospect peut être précisé en Achat ou en Location.");
        }
        if (CLOSED.contains(dossier.getStatus())) {
            throw conflict("Ce dossier est clôturé : son type ne change plus.");
        }
        // Une agence qui a publié ses propres règles pour le type visé peut ne pas avoir l'étape.
        String code = dossier.getStatusCode();
        boolean known =
                code == null
                        || workflows
                                .resolve(orgId, target)
                                .map(w -> w.state(code).isPresent())
                                .orElse(false);
        if (!known) {
            throw conflict(
                    "L'étape actuelle du dossier n'existe pas dans les règles des dossiers "
                            + TARGETS.get(target)
                            + " de l'agence.");
        }

        dossier.setCaseType(target);
        dossier.setUpdatedAt(LocalDateTime.now());
        Dossier saved = dossierRepository.save(dossier);
        // L'affaire déjà ouverte a été créée comme un achat par défaut : elle suit le type.
        deals.caseTypeChanged(saved);
        matching.caseTypeChanged(saved);

        String actor = CurrentUser.displayName().orElse("Système");
        String description =
                actor
                        + " a précisé le projet : dossier "
                        + TARGETS.get(target)
                        + " (était Prospect)";
        activityService.logActivity(
                saved.getId(),
                ActivityType.CASE_TYPE_CHANGED,
                description,
                Map.of("previousCaseType", current, "caseType", target));
        if (auditEventService != null) {
            try {
                auditEventService.logEvent(
                        "DOSSIER", saved.getId(), "CASE_TYPE_CHANGED", description);
            } catch (Exception e) {
                log.warn("Failed to audit case type change for dossier {}", saved.getId(), e);
            }
        }
        if (searchService != null) {
            searchService.indexDossier(saved);
        }
        return dossierMapper.toResponse(saved);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
