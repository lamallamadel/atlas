package com.example.backend.listingalert;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.integrations.IntegrationFeedRepository;
import com.example.backend.listingalert.ListingAlertRules.Facts;
import com.example.backend.listingalert.ListingAlertRules.Feed;
import com.example.backend.listingalert.ListingAlertRules.Finding;
import com.example.backend.listingalert.ListingAlertRules.NightFacts;
import com.example.backend.listingalert.ListingAlertRules.Portal;
import com.example.backend.listingalert.ListingAlertRules.PriceRange;
import com.example.backend.listingalert.ListingAlertRules.Twin;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PriceReferenceService;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.AnnoncePublicationService;
import com.example.backend.service.AnnonceQualityService;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refait les contrôles de diffusion d'une annonce après chaque écriture validée (SF-33, lot 3) et
 * met ses alertes d'accord avec ce qu'il relève : il ouvre, met à jour ou clôt des alertes, et ne
 * touche jamais à l'annonce (EX-AGT-103).
 *
 * <p>Il n'ouvre rien tant que l'agent « Diffusion des annonces » ne travaille pas. Une annonce qui
 * n'est plus publiée perd ses alertes ouvertes dans tous les cas : elles n'ont plus d'objet.
 *
 * <p>Le contrôle de nuit ({@link ListingAlertNightJob}) refait ces contrôles sur chaque annonce
 * publiée (le prix d'une voisine a pu déplacer la fourchette du quartier) et ajoute ce qui ne tient
 * pas à une écriture de l'annonce (EX-AGT-101) : flux non lu depuis 48 heures, bien conclu encore
 * publié, annonce sans demande depuis 30 jours.
 */
@Service
public class ListingAlertChecker {

    private static final Logger log = LoggerFactory.getLogger(ListingAlertChecker.class);

    /** Le contrôle de nuit refait ceux de l'écriture et ajoute les siens. */
    private static final Set<ListingAlertKind> ALL;

    static {
        Set<ListingAlertKind> all = EnumSet.copyOf(ListingAlertRules.ON_CHANGE);
        all.addAll(ListingAlertRules.NIGHT);
        ALL = Set.copyOf(all);
    }

    private final ListingAlertRepository alerts;
    private final AnnonceRepository annonces;
    private final AnnonceQualityService quality;
    private final PriceReferenceService prices;
    private final IntegrationFeedRepository feeds;
    private final DossierRepository dossiers;
    private final ListingCheckRepository checks;
    private final ListingAlertNotifier notifier;
    private final AgentsService agents;
    private final OrgScope orgScope;
    private final TransactionTemplate newTransaction;
    private final int outlierPercent;

    public ListingAlertChecker(
            ListingAlertRepository alerts,
            AnnonceRepository annonces,
            AnnonceQualityService quality,
            PriceReferenceService prices,
            IntegrationFeedRepository feeds,
            DossierRepository dossiers,
            ListingCheckRepository checks,
            ListingAlertNotifier notifier,
            AgentsService agents,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager,
            @Value("${atlas.listing-alerts.price-outlier-percent:40}") int outlierPercent) {
        this.alerts = alerts;
        this.annonces = annonces;
        this.quality = quality;
        this.prices = prices;
        this.feeds = feeds;
        this.dossiers = dossiers;
        this.checks = checks;
        this.notifier = notifier;
        this.agents = agents;
        this.orgScope = orgScope;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.outlierPercent = Math.max(0, outlierPercent);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onListingChange(ListingCheckRequested event) {
        try {
            newTransaction.executeWithoutResult(
                    status ->
                            orgScope.run(
                                    event.orgId(), () -> check(event.orgId(), event.annonceId())));
        } catch (RuntimeException e) {
            // L'annonce est enregistrée ; ses alertes seront remises d'accord au prochain contrôle.
            log.warn(
                    "Contrôle de diffusion de l'annonce {} non fait : {}",
                    event.annonceId(),
                    e.getMessage());
        }
    }

    /** Contrôle l'annonce, puis celles dont l'alerte de doublon dépend d'elle. */
    void check(String orgId, Long annonceId) {
        boolean running = agents.running(orgId, AgentKey.SYNDICATION);
        Annonce annonce = find(orgId, annonceId);
        reconcile(orgId, annonceId, annonce, running, ListingAlertRules.ON_CHANGE, null);
        if (!running) {
            return;
        }
        Set<Long> related = new LinkedHashSet<>();
        alerts.findByOrgIdAndKindAndStatusAndSignature(
                        orgId,
                        ListingAlertKind.DUPLICATE,
                        ListingAlertStatus.OPEN,
                        ListingAlertRules.duplicateSignature(annonceId))
                .forEach(a -> related.add(a.getAnnonceId()));
        if (published(annonce)) {
            twins(annonce).stream()
                    .filter(t -> t.getId() > annonceId)
                    .forEach(t -> related.add(t.getId()));
        }
        related.remove(annonceId);
        for (Long id : related) {
            reconcile(orgId, id, find(orgId, id), true, ListingAlertRules.ON_CHANGE, null);
        }
    }

    /**
     * Contrôle de nuit d'une agence. Chaque étape a sa transaction : une annonce qui échoue
     * n'arrête pas les autres, et rien n'est fait si l'agent de diffusion ne travaille pas.
     */
    public void night(String orgId, LocalDateTime now) {
        night(
                orgId,
                now,
                step -> newTransaction.executeWithoutResult(status -> orgScope.run(orgId, step)));
    }

    /** Le même contrôle dans la transaction de l'appelant (tests). */
    void nightInline(String orgId, LocalDateTime now) {
        night(orgId, now, step -> orgScope.run(orgId, step));
    }

    private void night(String orgId, LocalDateTime now, Consumer<Runnable> each) {
        boolean[] running = {false};
        List<Long> published = new ArrayList<>();
        each.accept(
                () -> {
                    running[0] = agents.running(orgId, AgentKey.SYNDICATION);
                    if (running[0]) {
                        annonces.findByStatusAndOrgId(AnnonceStatus.PUBLISHED, orgId)
                                .forEach(a -> published.add(a.getId()));
                        checkFeeds(orgId, !published.isEmpty(), now);
                    }
                });
        if (!running[0]) {
            return;
        }
        for (Long id : published) {
            try {
                each.accept(() -> reconcile(orgId, id, find(orgId, id), true, ALL, now));
            } catch (RuntimeException e) {
                log.warn("Contrôle de nuit de l'annonce {} non fait : {}", id, e.getMessage());
            }
        }
        each.accept(() -> closeWithoutObject(orgId, new HashSet<>(published)));
    }

    /**
     * Un flux de l'agence que son portail ne lit plus. Sans annonce publiée, le flux est vide :
     * rien à signaler, et l'alerte ouverte se clôt.
     */
    private void checkFeeds(String orgId, boolean hasPublished, LocalDateTime now) {
        for (Portal portal : Portal.values()) {
            Optional<Finding> finding =
                    hasPublished
                            ? feeds.findFirstByOrgIdAndKindAndUserIdIsNull(
                                            orgId, Kind.valueOf(portal.name()))
                                    .flatMap(
                                            f ->
                                                    ListingAlertRules.feedStale(
                                                            new Feed(
                                                                    portal,
                                                                    f.getCreatedAt(),
                                                                    f.getLastFetchedAt()),
                                                            now))
                            : Optional.empty();
            ListingAlert current = openOnFeed(orgId, portal);
            if (finding.isEmpty()) {
                if (current != null) {
                    current.fixed();
                }
            } else if (current != null) {
                refreshIfChanged(current, finding.get());
            } else if (!alerts.existsByOrgIdAndPortalAndKindAndStatusAndSignature(
                    orgId,
                    portal,
                    ListingAlertKind.FEED_STALE,
                    ListingAlertStatus.IGNORED,
                    finding.get().signature())) {
                notifier.opened(
                        alerts.save(ListingAlert.openOnFeed(orgId, portal, finding.get())), null);
            }
        }
    }

    /** Le portail vient de lire le flux : l'alerte n'attend pas la nuit pour se clore. */
    @EventListener
    public void onFeedRead(FeedRead event) {
        if (event.kind() == Kind.ICAL) {
            return;
        }
        try {
            ListingAlert current = openOnFeed(event.orgId(), Portal.valueOf(event.kind().name()));
            if (current != null) {
                current.fixed();
                alerts.save(current);
            }
        } catch (RuntimeException e) {
            // Le flux est servi ; l'alerte se clora au contrôle de nuit.
            log.warn("Alerte de flux de {} non close : {}", event.orgId(), e.getMessage());
        }
    }

    private ListingAlert openOnFeed(String orgId, Portal portal) {
        return alerts
                .findByOrgIdAndPortalAndKindAndStatus(
                        orgId, portal, ListingAlertKind.FEED_STALE, ListingAlertStatus.OPEN)
                .stream()
                .findFirst()
                .orElse(null);
    }

    /** Alertes restées ouvertes sur une annonce qui n'est plus publiée. */
    private void closeWithoutObject(String orgId, Set<Long> published) {
        for (ListingAlert a : alerts.findByOrgIdAndStatus(orgId, ListingAlertStatus.OPEN)) {
            if (a.getAnnonceId() != null && !published.contains(a.getAnnonceId())) {
                a.fixed();
            }
        }
    }

    /**
     * @param scope natures que ce passage contrôle : une nature hors du passage garde son alerte
     * @param now heure du contrôle de nuit ; {@code null} pour un contrôle après une écriture
     */
    private void reconcile(
            String orgId,
            Long annonceId,
            Annonce annonce,
            boolean running,
            Set<ListingAlertKind> scope,
            LocalDateTime now) {
        Map<ListingAlertKind, ListingAlert> open = new EnumMap<>(ListingAlertKind.class);
        for (ListingAlert a :
                alerts.findByOrgIdAndAnnonceIdAndStatus(
                        orgId, annonceId, ListingAlertStatus.OPEN)) {
            open.put(a.getKind(), a);
        }
        if (!published(annonce)) {
            open.values().forEach(ListingAlert::fixed);
            return;
        }
        if (!running) {
            return;
        }
        Map<ListingAlertKind, Finding> found = new EnumMap<>(ListingAlertKind.class);
        for (Finding f : ListingAlertRules.check(facts(orgId, annonce))) {
            found.put(f.kind(), f);
        }
        if (now != null) {
            for (Finding f : ListingAlertRules.night(nightFacts(orgId, annonce, now))) {
                found.put(f.kind(), f);
            }
        }
        for (ListingAlertKind kind : scope) {
            Finding finding = found.get(kind);
            ListingAlert current = open.get(kind);
            if (finding == null) {
                if (current != null) {
                    current.fixed();
                }
            } else if (current != null) {
                refreshIfChanged(current, finding);
            } else if (!alerts.existsByOrgIdAndAnnonceIdAndKindAndStatusAndSignature(
                    orgId, annonceId, kind, ListingAlertStatus.IGNORED, finding.signature())) {
                notifier.opened(alerts.save(ListingAlert.open(orgId, annonceId, finding)), annonce);
            }
        }
        checked(orgId, annonceId);
    }

    private static void refreshIfChanged(ListingAlert current, Finding finding) {
        if (!finding.signature().equals(current.getSignature())
                || !ListingAlertRules.canonical(finding.detail())
                        .equals(ListingAlertRules.canonical(current.getDetail()))) {
            current.refresh(finding);
        }
    }

    /** Retient que l'annonce vient d'être contrôlée (chiffre « Annonces contrôlées »). */
    private void checked(String orgId, Long annonceId) {
        LocalDateTime at = LocalDateTime.now();
        checks.findById(annonceId)
                .ifPresentOrElse(
                        c -> c.at(at), () -> checks.save(new ListingCheck(annonceId, orgId, at)));
    }

    private NightFacts nightFacts(String orgId, Annonce a, LocalDateTime now) {
        Long won =
                dossiers.findConcludedOnAnnonce(orgId, a.getId(), DossierStatus.WON).stream()
                        .findFirst()
                        .orElse(null);
        Long requests =
                dossiers.countByAnnonceIdAndCreatedAtAfter(
                        a.getId(), now.minusDays(ListingAlertRules.NO_REQUEST_DAYS));
        return new NightFacts(won, publishedAt(a), requests == null ? 0 : requests, now);
    }

    /**
     * Dernière publication de l'annonce, écrite par {@code AnnoncePublicationService}. Une annonce
     * publiée avant que cette date existe n'en a pas : sa création en tient lieu.
     */
    static LocalDateTime publishedAt(Annonce a) {
        Object value =
                a.getMeta() == null
                        ? null
                        : a.getMeta().get(AnnoncePublicationService.META_PUBLISHED_AT);
        if (value instanceof String text && !text.isBlank()) {
            try {
                return LocalDateTime.parse(text);
            } catch (DateTimeParseException e) {
                // Valeur illisible : on retombe sur la création.
            }
        }
        return a.getCreatedAt();
    }

    private Facts facts(String orgId, Annonce a) {
        Set<Portal> portals = EnumSet.noneOf(Portal.class);
        if (feeds.findFirstByOrgIdAndKindAndUserIdIsNull(orgId, Kind.MUBAWAB).isPresent()) {
            portals.add(Portal.MUBAWAB);
        }
        if (feeds.findFirstByOrgIdAndKindAndUserIdIsNull(orgId, Kind.AVITO).isPresent()) {
            portals.add(Portal.AVITO);
        }
        Twin older =
                twins(a).stream()
                        .filter(t -> t.getId() < a.getId())
                        .findFirst()
                        .map(t -> new Twin(t.getId(), t.getTitle()))
                        .orElse(null);
        // Le repère de prix est en dirhams : une annonce dans une autre devise ne s'y compare pas.
        PriceRange range =
                a.getCurrency() != null && !"MAD".equalsIgnoreCase(a.getCurrency().trim())
                        ? null
                        : prices.districtReferenceFor(a)
                                .map(
                                        r ->
                                                new PriceRange(
                                                        r.low(),
                                                        r.high(),
                                                        r.area(),
                                                        r.comparables()))
                                .orElse(null);
        return new Facts(
                ListingAlertRules.emptyFields(a),
                portals,
                quality.photoCount(a),
                quality.minPhotos(),
                older,
                a.getPrice(),
                range,
                outlierPercent);
    }

    /** Annonces publiées de l'agence à la même adresse, de même surface et de même transaction. */
    private List<Annonce> twins(Annonce a) {
        String address = ListingAlertRules.normalize(a.getAddress());
        if (address.isEmpty()
                || a.getCity() == null
                || a.getCity().isBlank()
                || a.getType() == null
                || a.getSurface() == null
                || a.getSurface() <= 0) {
            return List.of();
        }
        return annonces
                .findTwinCandidates(
                        a.getOrgId(),
                        AnnonceStatus.PUBLISHED,
                        a.getId(),
                        a.getCity().trim(),
                        a.getType(),
                        a.getSurface())
                .stream()
                .filter(t -> address.equals(ListingAlertRules.normalize(t.getAddress())))
                .toList();
    }

    private Annonce find(String orgId, Long annonceId) {
        return annonces.findById(annonceId).filter(a -> orgId.equals(a.getOrgId())).orElse(null);
    }

    private static boolean published(Annonce a) {
        return a != null && a.getStatus() == AnnonceStatus.PUBLISHED;
    }
}
