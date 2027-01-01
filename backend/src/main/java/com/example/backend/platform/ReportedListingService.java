package com.example.backend.platform;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceReport;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.OwnerAnnonceService;
import com.example.backend.owner.PlatformAlert;
import com.example.backend.repository.AnnonceReportRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.AnnoncePublicationService;
import com.example.backend.service.AnnonceReportService;
import com.example.backend.service.AnnonceService;
import com.example.backend.util.CurrentUser;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Annonces signalées par les visiteurs, vues par l'équipe Atlas (SF-26, lot 3). L'agence traite ses
 * propres signalements ; Atlas traite ceux des particuliers, et peut suspendre toute annonce
 * signalée, même si l'agence a écarté le signalement.
 */
@Service
public class ReportedListingService {

    static final Set<String> VIEWS = Set.of("OPEN", "DISMISSED", "HELD", "ALL");

    /** Signalement, sans l'adresse IP ni le navigateur du visiteur. */
    public record ReportView(
            Long id,
            String reasonCode,
            String comment,
            String reporterEmail,
            String status,
            String resolution,
            String resolutionComment,
            boolean closedByAtlas,
            LocalDateTime closedAt,
            LocalDateTime createdAt,
            /** LISTING : depuis la fiche ; ASSISTANT : depuis l'assistant du portail (SF-33). */
            String origin) {

        static ReportView of(AnnonceReport r) {
            return new ReportView(
                    r.getId(),
                    r.getReasonCode(),
                    r.getComment(),
                    r.getReporterEmail(),
                    r.getStatus(),
                    r.getResolution(),
                    r.getResolutionComment(),
                    r.isClosedByPlatform(),
                    r.getClosedAt(),
                    r.getCreatedAt(),
                    r.getOrigin());
        }
    }

    public record ReportedListing(
            Long annonceId,
            String title,
            String city,
            BigDecimal price,
            String status,
            String orgId,
            String organizationName,
            boolean privateOwner,
            LocalDateTime heldAt,
            String holdMessage,
            List<ReportView> reports) {}

    private final AnnonceReportRepository reports;
    private final AnnonceRepository annonces;
    private final OrganizationRepository organizations;
    private final AnnonceService annonceService;
    private final AnnoncePublicationService publication;
    private final OrgScope orgScope;
    private final ApplicationEventPublisher events;
    private final String publicBaseUrl;

    public ReportedListingService(
            AnnonceReportRepository reports,
            AnnonceRepository annonces,
            OrganizationRepository organizations,
            AnnonceService annonceService,
            AnnoncePublicationService publication,
            OrgScope orgScope,
            ApplicationEventPublisher events,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.reports = reports;
        this.annonces = annonces;
        this.organizations = organizations;
        this.annonceService = annonceService;
        this.publication = publication;
        this.orgScope = orgScope;
        this.events = events;
        this.publicBaseUrl = publicBaseUrl;
    }

    /** La plus ancienne attente d'abord. */
    @Transactional(readOnly = true)
    public Page<ReportedListing> list(String view, Pageable page) {
        if (!VIEWS.contains(view)) {
            throw PlatformErrors.bad("VIEW_INVALID: OPEN, DISMISSED, HELD ou ALL attendu.");
        }
        return orgScope.unfiltered(
                () -> {
                    Page<Long> ids = reports.findReportedAnnonceIds(view, page);
                    Map<Long, Annonce> byId =
                            annonces.findAllById(ids.getContent()).stream()
                                    .collect(Collectors.toMap(Annonce::getId, Function.identity()));
                    Map<Long, List<AnnonceReport>> byAnnonce =
                            reports.findByAnnonceIdInOrderByCreatedAtDesc(ids.getContent()).stream()
                                    .collect(Collectors.groupingBy(AnnonceReport::getAnnonceId));
                    return ids.map(id -> view(byId.get(id), byAnnonce.get(id)));
                });
    }

    /**
     * Suspend l'annonce et empêche l'annonceur de la republier lui-même (R-PLT-24). Vaut aussi pour
     * une annonce déjà hors ligne : elle ne reviendra pas sans l'accord d'Atlas.
     */
    @Transactional
    public ReportedListing suspend(Long annonceId, String rawMessage) {
        String message = PlatformErrors.requireReason(rawMessage);
        Annonce annonce = reported(annonceId);
        AnnonceStatus status = AnnonceStatus.normalize(annonce.getStatus());
        if (annonce.getPlatformHeldAt() != null) {
            throw PlatformErrors.conflict(
                    "LISTING_ALREADY_HELD: cette annonce est déjà suspendue par Atlas.");
        }
        if (status == AnnonceStatus.ARCHIVED) {
            throw PlatformErrors.conflict(
                    "LISTING_ARCHIVED: cette annonce est archivée, elle ne peut plus revenir.");
        }
        return orgScope.as(
                annonce.getOrgId(),
                () -> {
                    List<AnnonceReport> all = reportsOf(annonceId);
                    String reasonCode =
                            AnnonceReportService.SUSPEND_REASON_BY_REPORT.getOrDefault(
                                    all.getFirst().getReasonCode(), "MOD_OTHER");
                    if (status == AnnonceStatus.PUBLISHED) {
                        annonceService.applyTransition(
                                annonceId,
                                AnnoncePublicationService.T_SUSPEND,
                                reasonCode,
                                message);
                    }
                    publication.hold(annonce, reasonCode, message);
                    if (isPrivateOwner(annonce)) {
                        // Même circuit qu'un refus de modération : il corrige, puis renvoie.
                        annonce.setModerationStatus(OwnerAnnonceService.MOD_REJECTED);
                        annonce.setModerationNote(message);
                    }
                    annonce.setUpdatedAt(LocalDateTime.now());
                    annonces.saveAndFlush(annonce);
                    closeOpen(all, AnnonceReport.RESOLUTION_ANNONCE_SUSPENDED, message);
                    tell(
                            annonce,
                            "Annonce suspendue par Atlas",
                            "Votre annonce « "
                                    + annonce.getTitle()
                                    + " » n'est plus en ligne : "
                                    + message);
                    return view(annonce, all);
                });
    }

    /** Écarte les signalements ouverts d'une annonce de particulier ; elle reste en ligne. */
    @Transactional
    public ReportedListing dismiss(Long annonceId, String rawReason) {
        String reason = PlatformErrors.requireReason(rawReason);
        Annonce annonce = reported(annonceId);
        if (!isPrivateOwner(annonce)) {
            throw PlatformErrors.conflict(
                    "AGENCY_DECIDES: c'est à l'agence d'écarter ce signalement. Vous pouvez"
                            + " suspendre l'annonce.");
        }
        return orgScope.as(
                annonce.getOrgId(),
                () -> {
                    List<AnnonceReport> all = reportsOf(annonceId);
                    if (closeOpen(all, AnnonceReport.RESOLUTION_DISMISSED, reason) == 0) {
                        throw PlatformErrors.conflict(
                                "NO_OPEN_REPORT: aucun signalement à traiter sur cette annonce.");
                    }
                    return view(annonce, all);
                });
    }

    /** Lève la suspension : l'annonceur peut republier, rien n'est publié à sa place. */
    @Transactional
    public ReportedListing release(Long annonceId, String rawReason) {
        PlatformErrors.requireReason(rawReason);
        Annonce annonce = reported(annonceId);
        if (annonce.getPlatformHeldAt() == null) {
            throw PlatformErrors.conflict(
                    "LISTING_NOT_HELD: cette annonce n'est pas suspendue par Atlas.");
        }
        return orgScope.as(
                annonce.getOrgId(),
                () -> {
                    publication.release(annonce);
                    if (OwnerAnnonceService.MOD_REJECTED.equals(annonce.getModerationStatus())) {
                        annonce.setModerationStatus(null);
                        annonce.setModerationNote(null);
                    }
                    annonce.setUpdatedAt(LocalDateTime.now());
                    annonces.saveAndFlush(annonce);
                    tell(
                            annonce,
                            "Suspension levée par Atlas",
                            "Vous pouvez republier votre annonce « " + annonce.getTitle() + " ».");
                    return view(annonce, reportsOf(annonceId));
                });
    }

    /** Seule une annonce signalée passe par ici ; 404 sinon. */
    private Annonce reported(Long annonceId) {
        return orgScope.unfiltered(
                () -> {
                    Annonce annonce = annonces.findById(annonceId).orElse(null);
                    if (annonce == null || reportsOf(annonceId).isEmpty()) {
                        throw PlatformErrors.notFound(
                                "LISTING_NOT_REPORTED: aucune annonce signalée avec ce numéro.");
                    }
                    return annonce;
                });
    }

    private List<AnnonceReport> reportsOf(Long annonceId) {
        return reports.findByAnnonceIdInOrderByCreatedAtDesc(List.of(annonceId));
    }

    private int closeOpen(List<AnnonceReport> all, String resolution, String comment) {
        List<AnnonceReport> open =
                all.stream().filter(r -> AnnonceReport.STATUS_OPEN.equals(r.getStatus())).toList();
        for (AnnonceReport r : open) {
            r.setStatus(AnnonceReport.STATUS_CLOSED);
            r.setResolution(resolution);
            r.setResolutionComment(comment);
            r.setClosedAt(LocalDateTime.now());
            r.setClosedBy(CurrentUser.id().orElse(null));
            r.setClosedByPlatform(true);
        }
        reports.saveAll(open);
        return open.size();
    }

    /** Agence : notification et e-mail aux responsables. Particulier : WhatsApp ou SMS. */
    private void tell(Annonce annonce, String subject, String text) {
        if (!isPrivateOwner(annonce)) {
            events.publishEvent(
                    AgencyAlert.of(
                            annonce.getOrgId(), subject, text, "/pro/annonces/" + annonce.getId()));
            return;
        }
        OrganizationEntity owner = organizations.findByOrgId(annonce.getOrgId()).orElse(null);
        if (owner == null || owner.getOwnerPhone() == null || annonce.getPropertyId() == null) {
            return;
        }
        events.publishEvent(
                new PlatformAlert(
                        PlatformAlert.Audience.OWNER,
                        owner.getOwnerPhone(),
                        null,
                        text,
                        "Atlas : " + subject,
                        "b" + annonce.getPropertyId(),
                        publicBaseUrl + "/proprietaire/biens/" + annonce.getPropertyId(),
                        true,
                        false));
    }

    private ReportedListing view(Annonce a, List<AnnonceReport> list) {
        return new ReportedListing(
                a.getId(),
                a.getTitle(),
                a.getCity(),
                a.getPrice(),
                AnnonceStatus.normalize(a.getStatus()).name(),
                a.getOrgId(),
                organizations
                        .findByOrgId(a.getOrgId())
                        .map(OrganizationEntity::getDisplayName)
                        .orElse(a.getOrgId()),
                isPrivateOwner(a),
                a.getPlatformHeldAt(),
                a.getPlatformHoldMessage(),
                list.stream().map(ReportView::of).toList());
    }

    private static boolean isPrivateOwner(Annonce a) {
        return OwnerAnnonceService.PUBLISHER_OWNER.equals(a.getPublisherKind());
    }
}
