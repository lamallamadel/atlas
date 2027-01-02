package com.example.backend.platform;

import com.example.backend.billing.AgencyInvoiceEntity;
import com.example.backend.billing.AgencyInvoiceRepository;
import com.example.backend.billing.InvoiceStatus;
import com.example.backend.billing.PaymentMethod;
import com.example.backend.billing.SubscriptionAccess;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entity.AnnonceReport;
import com.example.backend.mandate.AgencyVerificationService;
import com.example.backend.mandate.VerificationService;
import com.example.backend.owner.OwnerModerationService;
import com.example.backend.platform.ReportedListingService.ReportView;
import com.example.backend.portal.assistant.PortalAssistantNeutrality;
import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accueil de la console (EX-PLT-013) : ce qui attend une décision de l'équipe Atlas, l'attente la
 * plus ancienne d'abord. Rien n'est enregistré ici : chaque ligne vient de l'écran où elle se
 * traite, et disparaît quand elle y est traitée.
 */
@Service
public class PlatformTodoService {

    public enum Kind {
        AGENCY_VERIFICATION,
        PROPERTY_VERIFICATION,
        LISTING_REVIEW,
        REPORT,
        AGENCY_REQUEST,
        TRANSFER,
        TRIAL_ENDING,
        /** Écart de neutralité de l'assistant du portail commun (SF-33, EX-AGT-111). */
        NEUTRALITY_GAP
    }

    /** Un essai apparaît quand il lui reste 7 jours, et jusqu'à la fin de son délai de grâce. */
    static final int TRIAL_NOTICE_DAYS = 7;

    /** L'agence a 3 jours pour traiter un signalement avant qu'il remonte à Atlas. */
    static final int AGENCY_REPORT_DAYS = 3;

    /** Au-delà, l'écran renvoie vers les files, qui ont des pages. */
    static final int MAX_ITEMS = 100;

    private static final int MAX_REPORTED = 500;

    /**
     * @param since début de l'attente, qui donne l'ordre
     * @param targetId identifiant dans l'écran de traitement (annonce, bien, demande, facture)
     * @param deadline fin de l'essai ou échéance de la facture ; vide sinon
     */
    public record Item(
            Kind kind,
            String orgId,
            Long targetId,
            String title,
            String detail,
            LocalDateTime since,
            LocalDateTime deadline,
            Long amountCents,
            String reference) {}

    /** {@code counts} compte tout, même au-delà des lignes renvoyées. */
    public record Todo(List<Item> items, Map<Kind, Integer> counts) {}

    private final AgencyVerificationService agencies;
    private final VerificationService properties;
    private final OwnerModerationService moderation;
    private final ReportedListingService reported;
    private final AgencyRequestService requests;
    private final AgencyInvoiceRepository invoices;
    private final SubscriptionService subscriptions;
    private final SuspendedOrganizations suspended;
    private final PortalAssistantNeutrality neutrality;

    public PlatformTodoService(
            AgencyVerificationService agencies,
            VerificationService properties,
            OwnerModerationService moderation,
            ReportedListingService reported,
            AgencyRequestService requests,
            AgencyInvoiceRepository invoices,
            SubscriptionService subscriptions,
            SuspendedOrganizations suspended,
            PortalAssistantNeutrality neutrality) {
        this.agencies = agencies;
        this.properties = properties;
        this.moderation = moderation;
        this.reported = reported;
        this.requests = requests;
        this.invoices = invoices;
        this.subscriptions = subscriptions;
        this.suspended = suspended;
        this.neutrality = neutrality;
    }

    @Transactional(readOnly = true)
    public Todo todo() {
        LocalDateTime now = LocalDateTime.now();
        List<Item> items = new ArrayList<>();
        Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
        for (Kind k :
                List.of(
                        Kind.AGENCY_VERIFICATION,
                        Kind.PROPERTY_VERIFICATION,
                        Kind.LISTING_REVIEW,
                        Kind.REPORT)) {
            counts.put(k, 0);
        }
        agencyVerifications(items);
        propertyVerifications(items);
        listingReviews(items);
        reports(items, now);
        if (CurrentUser.hasAnyRole("SUPER_ADMIN")) {
            for (Kind k :
                    List.of(
                            Kind.AGENCY_REQUEST,
                            Kind.TRANSFER,
                            Kind.TRIAL_ENDING,
                            Kind.NEUTRALITY_GAP)) {
                counts.put(k, 0);
            }
            requests(items);
            subscriptions(items, now);
            neutralityGaps(items, now);
        }
        items.forEach(i -> counts.merge(i.kind(), 1, Integer::sum));
        items.sort(
                Comparator.comparing(
                        Item::since, Comparator.nullsFirst(Comparator.naturalOrder())));
        return new Todo(items.stream().limit(MAX_ITEMS).toList(), counts);
    }

    private void agencyVerifications(List<Item> items) {
        for (AgencyVerificationService.PendingAgency a : agencies.pending()) {
            items.add(
                    item(
                            Kind.AGENCY_VERIFICATION,
                            a.orgId(),
                            null,
                            a.name(),
                            String.join(", ", a.cities()),
                            a.requestedAt()));
        }
    }

    private void propertyVerifications(List<Item> items) {
        for (VerificationService.PendingProperty p : properties.pendingProperties()) {
            items.add(
                    item(
                            Kind.PROPERTY_VERIFICATION,
                            p.ownerOrgId(),
                            p.id(),
                            p.title(),
                            p.city(),
                            p.requestedAt()));
        }
    }

    private void listingReviews(List<Item> items) {
        for (OwnerModerationService.PendingAnnonce a : moderation.pending()) {
            items.add(
                    item(
                            Kind.LISTING_REVIEW,
                            a.ownerOrgId(),
                            a.id(),
                            a.title(),
                            a.ownerName(),
                            a.requestedAt()));
        }
    }

    /** Particuliers : tout de suite. Agences : seulement si elles n'ont pas répondu. */
    private void reports(List<Item> items, LocalDateTime now) {
        for (ReportedListingService.ReportedListing l :
                reported.list("OPEN", PageRequest.of(0, MAX_REPORTED))) {
            LocalDateTime since =
                    l.reports().stream()
                            .filter(r -> AnnonceReport.STATUS_OPEN.equals(r.status()))
                            .map(ReportView::createdAt)
                            .min(Comparator.naturalOrder())
                            .orElse(now);
            if (l.privateOwner() || since.isBefore(now.minusDays(AGENCY_REPORT_DAYS))) {
                items.add(
                        item(
                                Kind.REPORT,
                                l.orgId(),
                                l.annonceId(),
                                l.title(),
                                l.organizationName(),
                                since));
            }
        }
    }

    private void requests(List<Item> items) {
        for (AgencyRequestEntity r :
                requests.list(
                        AgencyRequestEntity.Status.PENDING, PageRequest.of(0, MAX_REPORTED))) {
            items.add(
                    item(
                            Kind.AGENCY_REQUEST,
                            null,
                            r.getId(),
                            r.getAgencyName(),
                            r.getCity(),
                            r.getCreatedAt()));
        }
    }

    private void subscriptions(List<Item> items, LocalDateTime now) {
        Map<String, SubscriptionService.PlatformRow> rows =
                subscriptions.platformRows().stream()
                        .collect(Collectors.toMap(SubscriptionService.PlatformRow::orgId, r -> r));
        for (AgencyInvoiceEntity i : invoices.findByStatusOrderByDueAtAsc(InvoiceStatus.OPEN)) {
            if (i.getPaymentMethod() != PaymentMethod.TRANSFER) {
                continue; // la carte se confirme toute seule
            }
            SubscriptionService.PlatformRow row = rows.get(i.getOrgId());
            items.add(
                    new Item(
                            Kind.TRANSFER,
                            i.getOrgId(),
                            i.getId(),
                            row == null ? i.getOrgId() : row.agencyName(),
                            null,
                            i.getIssuedAt(),
                            i.getDueAt(),
                            i.getAmountTtcCents(),
                            i.getNumber()));
        }
        Set<String> out = suspended.orgIds();
        for (SubscriptionService.PlatformRow r : rows.values()) {
            boolean trial =
                    r.status() == SubscriptionStatus.TRIAL
                            && r.openInvoice() == null
                            && r.state() != SubscriptionAccess.State.READ_ONLY
                            && r.coveredUntil() != null;
            if (!trial || out.contains(r.orgId())) {
                continue;
            }
            LocalDateTime since = r.coveredUntil().minusDays(TRIAL_NOTICE_DAYS);
            if (since.isBefore(now)) {
                items.add(
                        new Item(
                                Kind.TRIAL_ENDING,
                                r.orgId(),
                                null,
                                r.agencyName(),
                                null,
                                since,
                                r.coveredUntil(),
                                null,
                                null));
            }
        }
    }

    /**
     * Un annonceur au-delà du seuil de neutralité sur 30 jours (D-AGT-17). Calculé à la lecture :
     * la ligne part quand l'écart repasse sous le seuil. Elle date du début du jour, la mesure
     * étant tenue par jour ; les particuliers, comptés ensemble, n'ont pas d'organisation.
     */
    private void neutralityGaps(List<Item> items, LocalDateTime now) {
        PortalAssistantNeutrality.Measure measure =
                neutrality.measure(PortalAssistantNeutrality.PERIOD_DAYS);
        for (PortalAssistantNeutrality.Row r : measure.rows()) {
            if (!r.beyond()) {
                continue;
            }
            items.add(
                    item(
                            Kind.NEUTRALITY_GAP,
                            r.advertiser(),
                            null,
                            r.owners() ? "Particuliers" : r.name(),
                            r.handoffShare()
                                    + " % des visiteurs transmis pour "
                                    + r.citedShare()
                                    + " % des annonces, soit "
                                    + Math.abs(r.gap())
                                    + " points d'écart sur "
                                    + measure.days()
                                    + " jours",
                            now.toLocalDate().atStartOfDay()));
        }
    }

    private static Item item(
            Kind kind,
            String orgId,
            Long targetId,
            String title,
            String detail,
            LocalDateTime since) {
        return new Item(
                kind,
                orgId,
                targetId,
                title,
                detail == null || detail.isBlank() ? null : detail,
                since,
                null,
                null,
                null);
    }
}
