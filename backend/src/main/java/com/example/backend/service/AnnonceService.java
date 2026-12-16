package com.example.backend.service;

import com.example.backend.brain.BrainScoringService;
import com.example.backend.brain.dto.DupliAnnonceDto;
import com.example.backend.dto.AnnonceBulkUpdateRequest;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.AnnonceMapper;
import com.example.backend.dto.AnnonceResponse;
import com.example.backend.dto.AnnonceUpdateRequest;
import com.example.backend.dto.BulkOperationResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.observability.MetricsService;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
public class AnnonceService {

    private final AnnonceRepository annonceRepository;
    private final AnnonceMapper annonceMapper;
    @Nullable private final SearchService searchService;
    private final MetricsService metricsService;
    @Nullable private final BrainScoringService brainScoringService;
    @Nullable private final OrganizationSettingsService organizationSettingsService;
    @Nullable private final ReverseMatchingService reverseMatchingService;
    private final AnnoncePublicationService publicationService;
    private final AnnonceQualityService qualityService;
    private final com.example.backend.repository.AnnonceReportRepository annonceReportRepository;

    private final SuspendedOrganizations suspended;

    public AnnonceService(
            AnnonceRepository annonceRepository,
            AnnonceMapper annonceMapper,
            @Autowired(required = false) @Nullable SearchService searchService,
            MetricsService metricsService,
            @Autowired(required = false) @Nullable BrainScoringService brainScoringService,
            @Autowired(required = false) @Nullable
                    OrganizationSettingsService organizationSettingsService,
            @Autowired(required = false) @Nullable ReverseMatchingService reverseMatchingService,
            AnnoncePublicationService publicationService,
            AnnonceQualityService qualityService,
            com.example.backend.repository.AnnonceReportRepository annonceReportRepository,
            SuspendedOrganizations suspended) {
        this.suspended = suspended;
        this.annonceReportRepository = annonceReportRepository;
        this.publicationService = publicationService;
        this.qualityService = qualityService;
        this.annonceRepository = annonceRepository;
        this.annonceMapper = annonceMapper;
        this.searchService = searchService;
        this.metricsService = metricsService;
        this.brainScoringService = brainScoringService;
        this.reverseMatchingService = reverseMatchingService;
        this.organizationSettingsService = organizationSettingsService;
    }

    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Autowired(required = false)
    void setEventPublisher(org.springframework.context.ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public AnnonceMapper getAnnonceMapper() {
        return this.annonceMapper;
    }

    @Transactional
    public AnnonceResponse create(AnnonceCreateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        // Soft duplicate detection
        Optional<Annonce> existing =
                annonceRepository.findByTitleAndCityAndAddress(
                        request.getTitle(), request.getCity(), request.getAddress());

        if (existing.isPresent()) {
            // In a real scenario, we might want to return a specific response or Header
            // For now, we'll just log it or we could throw a custom exception that the
            // controller
            // handles
            // The requirement says "returning existing dossier ID" or similar warning.
            // I'll add a log and continue, or I could return a special object.
            // Let's assume for now we just want to know about it.
        }

        Annonce annonce = annonceMapper.toEntity(request);
        annonce.setOrgId(orgId);

        LocalDateTime now = LocalDateTime.now();
        annonce.setCreatedAt(now);
        annonce.setUpdatedAt(now);

        // Une annonce naît en brouillon ; demander un autre statut passe par les règles de
        // publication (une annonce neuve ne peut être que publiée directement).
        AnnonceStatus requested = annonce.getStatus();
        annonce.setStatus(AnnonceStatus.DRAFT);
        if (requested != null && requested != AnnonceStatus.DRAFT) {
            changeStatus(orgId, annonce, requested);
        }

        Annonce saved = annonceRepository.save(annonce);
        if (searchService != null) {
            searchService.indexAnnonce(saved);
        }
        if (brainScoringService != null) {
            brainScoringService.triggerScoringAsync(saved.getId());
            brainScoringService.triggerFraudAsync(saved.getId());
            brainScoringService.triggerDuplicateCheckAsync(saved.getId());
        }
        triggerBuyerMatching(saved.getId());
        return annonceMapper.toResponse(saved);
    }

    @Cacheable(
            value = "annonce",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional(readOnly = true)
    public AnnonceResponse getById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Annonce annonce =
                annonceRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Annonce not found with id: " + id));

        if (!orgId.equals(annonce.getOrgId())) {
            throw new EntityNotFoundException("Annonce not found with id: " + id);
        }

        metricsService.incrementAnnonceView(annonce.getStatus().name());
        return annonceMapper.toResponse(annonce);
    }

    @CacheEvict(
            value = "annonce",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public AnnonceResponse update(Long id, AnnonceUpdateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Annonce annonce =
                annonceRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Annonce not found with id: " + id));

        if (!orgId.equals(annonce.getOrgId())) {
            throw new EntityNotFoundException("Annonce not found with id: " + id);
        }

        // Archived validation
        if (AnnonceStatus.ARCHIVED.equals(annonce.getStatus())
                && (request.getStatus() == null
                        || AnnonceStatus.ARCHIVED.equals(request.getStatus()))) {
            throw new IllegalStateException("Cannot update an archived annonce");
        }

        AnnonceStatus previous = annonce.getStatus();
        annonceMapper.updateEntity(annonce, request);
        AnnonceStatus requested = annonce.getStatus();
        annonce.setStatus(previous);
        if (requested != null && requested != previous) {
            changeStatus(orgId, annonce, requested);
        }

        annonce.setUpdatedAt(LocalDateTime.now());
        Annonce updated = annonceRepository.save(annonce);
        releaseDuplicatesOf(updated);
        if (searchService != null) {
            searchService.indexAnnonce(updated);
        }
        if (brainScoringService != null) {
            brainScoringService.triggerScoringAsync(updated.getId());
            brainScoringService.triggerFraudAsync(updated.getId());
            brainScoringService.triggerDuplicateCheckAsync(updated.getId());
        }
        triggerBuyerMatching(updated.getId());
        return annonceMapper.toResponse(updated);
    }

    @Transactional(readOnly = true)
    public Page<AnnonceResponse> list(
            AnnonceStatus requestedStatus, String q, String city, String type, Pageable pageable) {
        return list(requestedStatus, q, city, type, null, null, pageable);
    }

    /** Liste de l'agence avec filtres de catégorie et de pièces minimum (facultatifs). */
    @Transactional(readOnly = true)
    public Page<AnnonceResponse> list(
            AnnonceStatus requestedStatus,
            String q,
            String city,
            String type,
            String category,
            Integer roomsMin,
            Pageable pageable) {
        return list(requestedStatus, q, city, type, category, roomsMin, null, null, pageable);
    }

    /** Liste de l'agence avec, en plus, une fourchette de prix. */
    @Transactional(readOnly = true)
    public Page<AnnonceResponse> list(
            AnnonceStatus requestedStatus,
            String q,
            String city,
            String type,
            String category,
            Integer roomsMin,
            java.math.BigDecimal priceMin,
            java.math.BigDecimal priceMax,
            Pageable pageable) {
        return list(
                requestedStatus,
                q,
                city,
                type,
                category,
                roomsMin,
                priceMin,
                priceMax,
                false,
                pageable);
    }

    /** {@code toCheck} : seulement les doublons et risques de fraude pas encore validés. */
    @Transactional(readOnly = true)
    public Page<AnnonceResponse> list(
            AnnonceStatus requestedStatus,
            String q,
            String city,
            String type,
            String category,
            Integer roomsMin,
            java.math.BigDecimal priceMin,
            java.math.BigDecimal priceMax,
            boolean toCheck,
            Pageable pageable) {
        // ?status=ACTIVE des anciens clients
        final AnnonceStatus status = AnnonceStatus.normalize(requestedStatus);

        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        // IMPORTANT: base spec = tenant isolation
        Specification<Annonce> spec = (root, query, cb) -> cb.equal(root.get("orgId"), orgId);

        if (status != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("status"), status));
        }

        if (toCheck) {
            spec = spec.and((root, query, cb) -> cb.isTrue(root.get("toCheck")));
        }

        if (q != null && !q.trim().isEmpty()) {
            String searchPattern = "%" + q.trim().toLowerCase() + "%";
            Long reference = reference(q);
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.or(
                                            criteriaBuilder.like(
                                                    criteriaBuilder.lower(root.get("title")),
                                                    searchPattern),
                                            criteriaBuilder.like(
                                                    criteriaBuilder.lower(root.get("description")),
                                                    searchPattern),
                                            criteriaBuilder.like(
                                                    criteriaBuilder.lower(root.get("category")),
                                                    searchPattern),
                                            criteriaBuilder.like(
                                                    criteriaBuilder.lower(root.get("city")),
                                                    searchPattern),
                                            criteriaBuilder.like(
                                                    criteriaBuilder.lower(root.get("district")),
                                                    searchPattern),
                                            reference == null
                                                    ? criteriaBuilder.disjunction()
                                                    : criteriaBuilder.equal(
                                                            root.get("id"), reference)));
        }

        if (city != null && !city.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("city"), city));
        }

        if (type != null && !type.trim().isEmpty()) {
            try {
                AnnonceType annonceType = AnnonceType.valueOf(type.toUpperCase());
                spec =
                        spec.and(
                                (root, query, criteriaBuilder) ->
                                        criteriaBuilder.equal(root.get("type"), annonceType));
            } catch (IllegalArgumentException e) {
            }
        }

        if (category != null && !category.trim().isEmpty()) {
            // Code (APARTMENT) ou libellé d'anciennes données (« Appartement ») : même catégorie.
            java.util.Set<String> wanted =
                    com.example.backend.entity.enums.PropertyCategory.spellings(category);
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.lower(root.get("category")).in(wanted));
        }

        if (roomsMin != null && roomsMin > 0) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.greaterThanOrEqualTo(
                                            root.<Integer>get("rooms"), roomsMin));
        }

        if (priceMin != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.greaterThanOrEqualTo(
                                            root.<java.math.BigDecimal>get("price"), priceMin));
        }
        if (priceMax != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.lessThanOrEqualTo(
                                            root.<java.math.BigDecimal>get("price"), priceMax));
        }

        Page<Annonce> annonces = annonceRepository.findAll(spec, pageable);
        return annonces.map(annonceMapper::toResponse);
    }

    /** Numéro d'annonce cherché (« 142 » ou « #142 »), sinon null. */
    private static Long reference(String q) {
        String digits = q.trim().replaceFirst("^#", "");
        return digits.matches("\\d{1,15}") ? Long.valueOf(digits) : null;
    }

    @Transactional(readOnly = true)
    public List<String> getDistinctCities() {
        return annonceRepository.findDistinctCities();
    }

    @CacheEvict(
            value = "annonce",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public void delete(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Annonce annonce =
                annonceRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Annonce not found with id: " + id));

        if (!orgId.equals(annonce.getOrgId())) {
            throw new EntityNotFoundException("Annonce not found with id: " + id);
        }

        annonceRepository.delete(annonce);
    }

    @Transactional
    public BulkOperationResponse bulkUpdate(AnnonceBulkUpdateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        int successCount = 0;
        int failureCount = 0;
        List<BulkOperationResponse.BulkOperationError> errors = new ArrayList<>();

        for (Long id : request.getIds()) {
            try {
                Annonce annonce =
                        annonceRepository
                                .findById(id)
                                .orElseThrow(
                                        () ->
                                                new EntityNotFoundException(
                                                        "Annonce not found with id: " + id));

                if (!orgId.equals(annonce.getOrgId())) {
                    throw new EntityNotFoundException("Annonce not found with id: " + id);
                }

                if (AnnonceStatus.ARCHIVED.equals(annonce.getStatus())) {
                    throw new IllegalStateException("Cannot update an archived annonce");
                }

                if (request.getUpdates() != null) {
                    if (request.getUpdates().getCity() != null) {
                        annonce.setCity(request.getUpdates().getCity());
                    }
                    AnnonceStatus requested =
                            AnnonceStatus.normalize(request.getUpdates().getStatus());
                    if (requested != null && requested != annonce.getStatus()) {
                        changeStatus(orgId, annonce, requested);
                    }
                }

                annonce.setUpdatedAt(LocalDateTime.now());
                annonceRepository.save(annonce);
                releaseDuplicatesOf(annonce);
                successCount++;
            } catch (Exception e) {
                failureCount++;
                errors.add(new BulkOperationResponse.BulkOperationError(id, e.getMessage()));
            }
        }

        return new BulkOperationResponse(successCount, failureCount, errors);
    }

    /**
     * Change le statut selon les règles de publication ({@link AnnoncePublicationService}) : 409 si
     * la transition n'existe pas, 400 si la publication est bloquée. Une suspension demandée par
     * simple changement de statut est une pause de l'agence ({@code OWNER_PAUSE}).
     */
    private void changeStatus(String orgId, Annonce annonce, AnnonceStatus requested) {
        AnnonceStatus target = AnnonceStatus.normalize(requested);
        String code = AnnoncePublicationService.transitionCode(annonce.getStatus(), target);
        if (code == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "TRANSITION_NOT_ALLOWED: impossible de passer de "
                            + annonce.getStatus()
                            + " à "
                            + target);
        }
        if (AnnoncePublicationService.T_PUBLISH.equals(code)) {
            checkAnnonceQuota(orgId);
        }
        publicationService.apply(
                annonce,
                code,
                AnnoncePublicationService.T_SUSPEND.equals(code) ? "OWNER_PAUSE" : null,
                null);
    }

    /**
     * Une annonce archivée n'est plus le double de personne : celles qui la désignaient ne sont
     * plus bloquées.
     */
    private void releaseDuplicatesOf(Annonce archived) {
        if (archived.getStatus() != AnnonceStatus.ARCHIVED) {
            return;
        }
        for (Annonce other :
                annonceRepository.findByOrgIdAndDuplicateOfId(
                        archived.getOrgId(), archived.getId())) {
            other.setDuplicateOfId(null);
            other.setDuplicateSimilarity(null);
            other.setDuplicateStatut(null);
            annonceRepository.save(other);
        }
    }

    /** Transitions possibles, qualité et signaux de confiance de l'annonce. */
    @Transactional(readOnly = true)
    public com.example.backend.dto.AnnoncePublicationResponse getPublication(Long id) {
        Annonce annonce = findEntityById(id);
        return com.example.backend.dto.AnnoncePublicationResponse.of(
                annonce,
                qualityService.evaluate(annonce),
                publicationService.options(annonce),
                AnnoncePublicationService.trustOverride(annonce),
                annonceReportRepository.countByOrgIdAndAnnonceIdAndStatus(
                        annonce.getOrgId(),
                        annonce.getId(),
                        com.example.backend.entity.AnnonceReport.STATUS_OPEN));
    }

    @CacheEvict(
            value = "annonce",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public AnnonceResponse applyTransition(
            Long id, String transitionCode, String reasonCode, String comment) {
        String orgId = TenantContext.getOrgId();
        Annonce annonce = findEntityById(id);
        if (AnnoncePublicationService.T_PUBLISH.equals(transitionCode)) {
            checkAnnonceQuota(orgId);
        }
        publicationService.apply(annonce, transitionCode, reasonCode, comment);
        annonce.setUpdatedAt(LocalDateTime.now());
        Annonce saved = annonceRepository.save(annonce);
        releaseDuplicatesOf(saved);
        if (searchService != null) {
            searchService.indexAnnonce(saved);
        }
        if (eventPublisher != null
                && AnnoncePublicationService.T_PUBLISH.equals(transitionCode)
                && saved.getMandateId() != null) {
            eventPublisher.publishEvent(
                    new com.example.backend.event.MandateAnnoncePublishedEvent(
                            saved.getId(), saved.getMandateId(), orgId));
        }
        return annonceMapper.toResponse(saved);
    }

    @CacheEvict(
            value = "annonce",
            key = "#id + '_' + T(com.example.backend.util.TenantContext).getOrgId()")
    @Transactional
    public com.example.backend.dto.AnnoncePublicationResponse overrideTrust(
            Long id, String reason) {
        Annonce annonce = findEntityById(id);
        publicationService.overrideTrust(annonce, reason);
        annonce.setUpdatedAt(LocalDateTime.now());
        annonceRepository.save(annonce);
        return getPublication(id);
    }

    @Transactional(readOnly = true)
    public List<DupliAnnonceDto> getDupliDtos(List<Long> annonceIds) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return annonceIds.stream()
                .map(id -> annonceRepository.findById(id).orElse(null))
                .filter(a -> a != null && orgId.equals(a.getOrgId()))
                .map(a -> new DupliAnnonceDto(a.getId(), a.getTitle(), a.getDescription()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Annonce findEntityById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Annonce annonce =
                annonceRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Annonce not found with id: " + id));

        if (!orgId.equals(annonce.getOrgId())) {
            throw new EntityNotFoundException("Annonce not found with id: " + id);
        }

        return annonce;
    }

    @Transactional(readOnly = true)
    public Page<Annonce> findAll(
            AnnonceStatus requestedStatus, String q, String city, String type, Pageable pageable) {
        return findAll(requestedStatus, q, city, type, pageable, false);
    }

    /**
     * {@code onePerProperty} (portail) : un bien publié par plusieurs annonceurs (mandats simples,
     * R-PROP-06) n'apparaît qu'une fois, sous sa plus ancienne annonce publiée.
     */
    public Page<Annonce> findAll(
            AnnonceStatus requestedStatus,
            String q,
            String city,
            String type,
            Pageable pageable,
            boolean onePerProperty) {
        return findAll(requestedStatus, q, city, type, pageable, onePerProperty, null);
    }

    /**
     * Critères du portail appliqués en base, avant la pagination : prix, surface, type de bien
     * (catégorie), quartier et nombre de pièces (fiche du bien liée ; une annonce sans bien ou au
     * nombre de pièces inconnu ne correspond pas quand le critère est posé).
     */
    public record PortalFilters(
            java.math.BigDecimal priceMin,
            java.math.BigDecimal priceMax,
            Double surfaceMin,
            Double surfaceMax,
            Integer rooms,
            String category,
            String district,
            String agencyOrgId,
            java.util.List<String> features,
            MapBounds bounds) {

        public PortalFilters(
                java.math.BigDecimal priceMin,
                java.math.BigDecimal priceMax,
                Double surfaceMin,
                Double surfaceMax,
                Integer rooms,
                String category,
                String district,
                String agencyOrgId) {
            this(
                    priceMin,
                    priceMax,
                    surfaceMin,
                    surfaceMax,
                    rooms,
                    category,
                    district,
                    agencyOrgId,
                    null,
                    null);
        }

        public PortalFilters(
                java.math.BigDecimal priceMin,
                java.math.BigDecimal priceMax,
                Double surfaceMin,
                Double surfaceMax,
                Integer rooms,
                String category,
                String district) {
            this(priceMin, priceMax, surfaceMin, surfaceMax, rooms, category, district, null);
        }

        /** {@code rooms} à partir duquel le critère devient « au moins » (4 = « 4 et plus »). */
        public static final int ROOMS_OR_MORE = 4;
    }

    /**
     * Zone de carte demandée par le portail. Les bords sont arrondis vers l'extérieur à la grille
     * des positions publiées ({@link com.example.backend.geo.PublicLocation#CELL}) : une annonce
     * est dans la zone si et seulement si sa case l'est, donc une suite de recherches n'apprend
     * rien de plus que la case déjà publiée.
     */
    public record MapBounds(double minLat, double minLng, double maxLat, double maxLng) {
        public static final double GRID = com.example.backend.geo.PublicLocation.CELL;
        public static final double MAX_SPAN = 5.0;

        /** Zone arrondie ; {@code null} si aucune zone n'est demandée, 400 si elle est invalide. */
        public static MapBounds of(Double minLat, Double minLng, Double maxLat, Double maxLng) {
            if (minLat == null && minLng == null && maxLat == null && maxLng == null) {
                return null;
            }
            if (minLat == null || minLng == null || maxLat == null || maxLng == null) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,
                        "BOUNDS_INCOMPLETE: minLat, minLng, maxLat et maxLng vont ensemble.");
            }
            if (minLat < -90
                    || maxLat > 90
                    || minLng < -180
                    || maxLng > 180
                    || minLat >= maxLat
                    || minLng >= maxLng
                    || maxLat - minLat > MAX_SPAN
                    || maxLng - minLng > MAX_SPAN) {
                throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,
                        "BOUNDS_INVALID: zone de carte invalide ou trop large.");
            }
            return new MapBounds(
                    Math.floor(minLat / GRID) * GRID,
                    Math.floor(minLng / GRID) * GRID,
                    Math.ceil(maxLat / GRID) * GRID,
                    Math.ceil(maxLng / GRID) * GRID);
        }
    }

    public Page<Annonce> findAll(
            AnnonceStatus requestedStatus,
            String q,
            String city,
            String type,
            Pageable pageable,
            boolean onePerProperty,
            PortalFilters portal) {
        // ?status=ACTIVE des anciens clients
        final AnnonceStatus status = AnnonceStatus.normalize(requestedStatus);
        Specification<Annonce> spec =
                (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();

        if (status != null) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("status"), status));
        }

        if (q != null && !q.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) -> {
                                String searchPattern = "%" + q.toLowerCase() + "%";
                                return criteriaBuilder.or(
                                        criteriaBuilder.like(
                                                criteriaBuilder.lower(root.get("title")),
                                                searchPattern),
                                        criteriaBuilder.like(
                                                criteriaBuilder.lower(root.get("description")),
                                                searchPattern),
                                        criteriaBuilder.like(
                                                criteriaBuilder.lower(root.get("category")),
                                                searchPattern),
                                        criteriaBuilder.like(
                                                criteriaBuilder.lower(root.get("city")),
                                                searchPattern));
                            });
        }

        if (city != null && !city.trim().isEmpty()) {
            spec =
                    spec.and(
                            (root, query, criteriaBuilder) ->
                                    criteriaBuilder.equal(root.get("city"), city));
        }

        if (type != null && !type.trim().isEmpty()) {
            try {
                AnnonceType annonceType = AnnonceType.valueOf(type.toUpperCase());
                spec =
                        spec.and(
                                (root, query, criteriaBuilder) ->
                                        criteriaBuilder.equal(root.get("type"), annonceType));
            } catch (IllegalArgumentException e) {
            }
        }

        // Recherche publique : sans les organisations suspendues par l'équipe Atlas (SF-26).
        // Presque toujours aucune : on évite alors un « not in » vide.
        final java.util.Set<String> hidden =
                portal != null || onePerProperty ? suspended.orgIds() : java.util.Set.of();
        if (!hidden.isEmpty()) {
            spec = spec.and((root, query, cb) -> cb.not(root.get("orgId").in(hidden)));
        }

        if (onePerProperty) {
            spec =
                    spec.and(
                            (root, query, cb) -> {
                                var sub = query.subquery(Long.class);
                                var other = sub.from(Annonce.class);
                                var sameProperty =
                                        cb.and(
                                                cb.equal(
                                                        other.get("propertyId"),
                                                        root.get("propertyId")),
                                                cb.equal(
                                                        other.get("status"),
                                                        AnnonceStatus.PUBLISHED));
                                // La carte du bien n'est jamais celle d'un annonceur masqué.
                                sub.select(cb.min(other.<Long>get("id")))
                                        .where(
                                                hidden.isEmpty()
                                                        ? sameProperty
                                                        : cb.and(
                                                                sameProperty,
                                                                cb.not(
                                                                        other.get("orgId")
                                                                                .in(hidden))));
                                return cb.or(
                                        cb.isNull(root.get("propertyId")),
                                        cb.equal(root.get("id"), sub));
                            });
        }

        if (portal != null) {
            spec = spec.and(portalSpec(portal));
        }

        return annonceRepository.findAll(spec, pageable);
    }

    /** Valeurs proposées par les filtres du portail : seulement ce qui est publié. */
    public record PortalFacets(
            java.util.List<String> cities,
            java.util.List<String> categories,
            java.util.List<String> districts) {}

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PortalFacets portalFacets(String city) {
        boolean withCity = city != null && !city.isBlank();
        return new PortalFacets(
                annonceRepository.findPublicCities(AnnonceStatus.PUBLISHED),
                withCity
                        ? annonceRepository.findPublicCategoriesInCity(
                                AnnonceStatus.PUBLISHED, city.trim())
                        : annonceRepository.findPublicCategories(AnnonceStatus.PUBLISHED),
                withCity
                        ? annonceRepository.findPublicDistrictsInCity(
                                AnnonceStatus.PUBLISHED, city.trim())
                        : java.util.List.of());
    }

    private static Specification<Annonce> portalSpec(PortalFilters f) {
        return (root, query, cb) -> {
            java.util.List<jakarta.persistence.criteria.Predicate> all =
                    new java.util.ArrayList<>();
            if (f.priceMin() != null) {
                all.add(cb.greaterThanOrEqualTo(root.get("price"), f.priceMin()));
            }
            if (f.priceMax() != null) {
                all.add(cb.lessThanOrEqualTo(root.get("price"), f.priceMax()));
            }
            if (f.surfaceMin() != null) {
                all.add(cb.greaterThanOrEqualTo(root.get("surface"), f.surfaceMin()));
            }
            if (f.surfaceMax() != null) {
                all.add(cb.lessThanOrEqualTo(root.get("surface"), f.surfaceMax()));
            }
            if (f.category() != null && !f.category().isBlank()) {
                all.add(
                        cb.equal(
                                cb.lower(root.get("category")), f.category().trim().toLowerCase()));
            }
            if (f.district() != null && !f.district().isBlank()) {
                String district = f.district().trim().toLowerCase();
                var sub = query.subquery(Long.class);
                var p = sub.from(com.example.backend.entity.PropertyEntity.class);
                sub.select(p.<Long>get("id"))
                        .where(
                                cb.equal(p.get("id"), root.get("propertyId")),
                                cb.equal(cb.lower(p.get("district")), district));
                all.add(cb.or(cb.exists(sub), cb.equal(cb.lower(root.get("address")), district)));
            }
            if (f.agencyOrgId() != null) {
                // Lot 4 : annonces de l'agence elle-même, jamais celles d'un particulier.
                all.add(cb.equal(root.get("orgId"), f.agencyOrgId()));
                all.add(
                        cb.or(
                                cb.isNull(root.get("publisherKind")),
                                cb.notEqual(root.get("publisherKind"), "OWNER")));
            }
            if (f.features() != null) {
                // Tous les équipements demandés (codes connus seulement), index « ,code, ».
                for (String code : f.features()) {
                    if (com.example.backend.entity.enums.AnnonceFeature.fromCode(code)
                            .isPresent()) {
                        all.add(
                                cb.like(
                                        root.<String>get("featuresIndex"),
                                        "%," + code.trim().toLowerCase() + ",%"));
                    }
                }
            }
            if (f.bounds() != null) {
                // Annonces sans point : jamais dans une zone de carte.
                all.add(
                        cb.between(
                                root.<Double>get("latitude"),
                                f.bounds().minLat(),
                                f.bounds().maxLat()));
                all.add(
                        cb.between(
                                root.<Double>get("longitude"),
                                f.bounds().minLng(),
                                f.bounds().maxLng()));
            }
            if (f.rooms() != null && f.rooms() > 0) {
                var sub = query.subquery(Long.class);
                var p = sub.from(com.example.backend.entity.PropertyEntity.class);
                jakarta.persistence.criteria.Predicate roomsMatch =
                        f.rooms() >= PortalFilters.ROOMS_OR_MORE
                                ? cb.greaterThanOrEqualTo(p.<Integer>get("rooms"), f.rooms())
                                : cb.equal(p.get("rooms"), f.rooms());
                sub.select(p.<Long>get("id"))
                        .where(cb.equal(p.get("id"), root.get("propertyId")), roomsMatch);
                // Pièces déclarées sur l'annonce elle-même, ou sur le bien rattaché.
                jakarta.persistence.criteria.Predicate ownRooms =
                        f.rooms() >= PortalFilters.ROOMS_OR_MORE
                                ? cb.greaterThanOrEqualTo(root.<Integer>get("rooms"), f.rooms())
                                : cb.equal(root.get("rooms"), f.rooms());
                all.add(cb.or(cb.exists(sub), ownRooms));
            }
            return cb.and(all.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    /** Quota d'annonces publiées de l'agence, vérifié avant chaque publication. */
    private void checkAnnonceQuota(String orgId) {
        if (organizationSettingsService == null) {
            return;
        }
        // findQuotas, pas getQuotas : son exception « pas de réglages », même rattrapée, annulerait
        // la transaction de publication. Agence sans réglages = aucun quota configuré.
        com.example.backend.dto.QuotaSettingsDto quotas =
                organizationSettingsService.findQuotas(orgId).orElse(null);
        if (quotas != null && quotas.getMaxAnnonces() != null && quotas.getMaxAnnonces() != -1) {
            long currentCount =
                    annonceRepository.countByOrgIdAndStatus(orgId, AnnonceStatus.PUBLISHED);
            if (currentCount >= quotas.getMaxAnnonces()) {
                throw new IllegalStateException(
                        "Annonce quota exceeded. Maximum allowed published annonces is "
                                + quotas.getMaxAnnonces()
                                + ".");
            }
        }
    }

    /**
     * Acheteurs correspondant à l'annonce, calculés en arrière-plan une fois la transaction
     * validée.
     */
    private void triggerBuyerMatching(Long annonceId) {
        if (reverseMatchingService == null) {
            return;
        }
        if (org.springframework.transaction.support.TransactionSynchronizationManager
                .isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(
                            new org.springframework.transaction.support
                                    .TransactionSynchronization() {
                                @Override
                                public void afterCommit() {
                                    reverseMatchingService.triggerAsync(annonceId);
                                }
                            });
        } else {
            reverseMatchingService.triggerAsync(annonceId);
        }
    }
}
