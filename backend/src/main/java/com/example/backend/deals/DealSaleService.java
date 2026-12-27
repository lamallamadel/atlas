package com.example.backend.deals;

import com.example.backend.dto.AppointmentUpdateRequest;
import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.AnnoncePublicationService;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.DossierService;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.example.backend.workflow.approval.StatusChangeApprovalService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Conclusion d'un dossier acheteur ou locataire : le bien, le prix final et la date sont gardés sur
 * l'affaire, avec le passage à « Gagné » ; l'annonce est retirée et les visites à venir annulées si
 * l'agent le demande.
 */
@Service
public class DealSaleService {

    private static final int MAX_OPTIONS = 6;

    /**
     * {@code annonceId} vide : le bien n'est pas dans Atlas. Montant en dirhams. Sans précision,
     * l'annonce reste en ligne et les visites restent prévues.
     */
    public record SaleRequest(
            Long annonceId,
            BigDecimal finalPrice,
            LocalDate closedOn,
            String wonReason,
            Boolean withdrawListing,
            Boolean cancelAppointments) {}

    public record ListingOption(
            Long id,
            String title,
            String city,
            BigDecimal price,
            String currency,
            boolean online) {}

    public record UpcomingVisit(Long id, LocalDateTime startTime, String location) {}

    /** Ce que l'écran propose avant de conclure ; {@code rental} : le prix est un loyer mensuel. */
    public record SaleForm(
            boolean rental,
            Long suggestedAnnonceId,
            List<ListingOption> listings,
            List<UpcomingVisit> upcoming) {}

    private final DossierRepository dossiers;
    private final OpportunityRepository opportunities;
    private final AnnonceRepository annonces;
    private final AnnonceDossierMatchRepository matches;
    private final AppointmentRepository appointments;
    private final DossierService dossierService;
    private final AnnonceService annonceService;
    private final AppointmentService appointmentService;
    private final ObjectProvider<StatusChangeApprovalService> approvals;
    private final EntityManager em;

    public DealSaleService(
            DossierRepository dossiers,
            OpportunityRepository opportunities,
            AnnonceRepository annonces,
            AnnonceDossierMatchRepository matches,
            AppointmentRepository appointments,
            DossierService dossierService,
            AnnonceService annonceService,
            AppointmentService appointmentService,
            ObjectProvider<StatusChangeApprovalService> approvals,
            EntityManager em) {
        this.dossiers = dossiers;
        this.opportunities = opportunities;
        this.annonces = annonces;
        this.matches = matches;
        this.appointments = appointments;
        this.dossierService = dossierService;
        this.annonceService = annonceService;
        this.appointmentService = appointmentService;
        this.approvals = approvals;
        this.em = em;
    }

    @Transactional(readOnly = true)
    public SaleForm form(Long dossierId) {
        Dossier d = requireBuyer(dossierId);
        List<AnnonceDossierMatch> proposed =
                matches.findByOrgIdAndDossierIdOrderByScoreDescIdAsc(org(), dossierId).stream()
                        .filter(m -> !"DISMISSED".equals(m.getStatus()))
                        .toList();
        Long visited =
                proposed.stream()
                        .filter(m -> m.getVisitAppointmentId() != null)
                        .max(Comparator.comparing(AnnonceDossierMatch::getVisitAppointmentId))
                        .map(AnnonceDossierMatch::getAnnonceId)
                        .orElse(null);
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(visited);
        ids.add(d.getAnnonceId());
        proposed.stream().map(AnnonceDossierMatch::getAnnonceId).forEach(ids::add);
        List<ListingOption> listings =
                ids.stream()
                        .filter(Objects::nonNull)
                        .limit(MAX_OPTIONS)
                        .map(this::ownAnnonce)
                        .flatMap(Optional::stream)
                        .filter(a -> status(a) != AnnonceStatus.ARCHIVED)
                        .map(
                                a ->
                                        new ListingOption(
                                                a.getId(),
                                                a.getTitle(),
                                                a.getCity(),
                                                a.getPrice(),
                                                a.getCurrency(),
                                                status(a) == AnnonceStatus.PUBLISHED))
                        .toList();
        Long suggested = visited != null ? visited : d.getAnnonceId();
        return new SaleForm(
                "CRM_LEAD_RENT".equals(d.getCaseType()),
                listings.stream().anyMatch(l -> l.id().equals(suggested)) ? suggested : null,
                listings,
                upcoming(dossierId).stream()
                        .map(a -> new UpcomingVisit(a.getId(), a.getStartTime(), a.getLocation()))
                        .toList());
    }

    /** Vide : l'affaire est conclue ; sinon la demande qui attend un manager. */
    @Transactional
    public Optional<StatusChangeApprovalService.RequestView> conclude(
            Long dossierId, SaleRequest in) {
        Dossier d = requireBuyer(dossierId);
        if (in.finalPrice() == null || in.finalPrice().signum() <= 0) {
            throw bad("Indiquez le prix final.");
        }
        if (in.finalPrice().precision() - in.finalPrice().scale() > 13) {
            throw bad("Le prix final est trop élevé.");
        }
        if (in.closedOn() == null || in.closedOn().isAfter(LocalDate.now())) {
            throw bad("La date de conclusion ne peut pas être dans le futur.");
        }
        Annonce annonce =
                in.annonceId() == null
                        ? null
                        : ownAnnonce(in.annonceId())
                                .orElseThrow(
                                        () -> new EntityNotFoundException("Annonce introuvable"));
        String won =
                dossierService.transitions(dossierId).transitions().stream()
                        .filter(t -> "WON".equals(String.valueOf(t.stage())))
                        .map(t -> t.statusCode())
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "Ce dossier ne peut pas être conclu depuis son"
                                                        + " étape actuelle."));
        DossierStatusPatchRequest patch = new DossierStatusPatchRequest();
        patch.setStatusCode(won);
        patch.setWonReason(in.wonReason());
        StatusChangeApprovalService approval = approvals.getIfAvailable();
        Optional<StatusChangeApprovalService.RequestView> waiting =
                approval == null ? Optional.empty() : approval.requestIfNeeded(dossierId, patch);
        if (waiting.isEmpty()) {
            dossierService.patchStatus(dossierId, patch);
            em.flush();
            em.refresh(d);
        }
        // En attente d'un manager, les détails sont gardés : ils ne se montrent qu'une fois gagné.
        if (d.getOpportunityId() != null) {
            opportunities
                    .findById(d.getOpportunityId())
                    .ifPresent(
                            o -> {
                                o.setAnnonceId(annonce == null ? null : annonce.getId());
                                o.setFinalPrice(in.finalPrice());
                                o.setClosedOn(in.closedOn());
                                opportunities.save(o);
                            });
        }
        if (waiting.isPresent()) {
            return waiting;
        }
        if (Boolean.TRUE.equals(in.withdrawListing())
                && annonce != null
                && status(annonce) != AnnonceStatus.ARCHIVED) {
            annonceService.applyTransition(
                    annonce.getId(), AnnoncePublicationService.T_ARCHIVE, null, null);
        }
        if (Boolean.TRUE.equals(in.cancelAppointments())) {
            for (AppointmentEntity a : upcoming(dossierId)) {
                AppointmentUpdateRequest cancel = new AppointmentUpdateRequest();
                cancel.setStatus(AppointmentStatus.CANCELLED);
                appointmentService.update(a.getId(), cancel);
            }
        }
        return Optional.empty();
    }

    private List<AppointmentEntity> upcoming(Long dossierId) {
        LocalDateTime now = LocalDateTime.now();
        return appointments.findByDossier_Id(dossierId).stream()
                .filter(a -> a.getStatus() == AppointmentStatus.SCHEDULED)
                .filter(a -> a.getStartTime() != null && a.getStartTime().isAfter(now))
                .sorted(Comparator.comparing(AppointmentEntity::getStartTime))
                .toList();
    }

    private Optional<Annonce> ownAnnonce(Long id) {
        return annonces.findById(id).filter(a -> org().equals(a.getOrgId()));
    }

    private static AnnonceStatus status(Annonce a) {
        return AnnonceStatus.normalize(a.getStatus());
    }

    private Dossier requireBuyer(Long id) {
        Dossier d =
                dossiers.findById(id)
                        .filter(x -> org().equals(x.getOrgId()))
                        .orElseThrow(() -> new EntityNotFoundException("Dossier introuvable"));
        if (!DossierWorkflowCatalog.isBuyer(d.getCaseType())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Ce dossier n'est pas celui d'un acheteur ou locataire.");
        }
        return d;
    }

    private static String org() {
        String org = TenantContext.getOrgId();
        if (org == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        return org;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
