package com.example.backend.listingalert;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.integrations.IntegrationFeedRepository;
import com.example.backend.listingalert.ListingAlertRules.Facts;
import com.example.backend.listingalert.ListingAlertRules.Finding;
import com.example.backend.listingalert.ListingAlertRules.Portal;
import com.example.backend.listingalert.ListingAlertRules.PriceRange;
import com.example.backend.listingalert.ListingAlertRules.Twin;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PriceReferenceService;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.service.AnnonceQualityService;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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
 */
@Service
public class ListingAlertChecker {

    private static final Logger log = LoggerFactory.getLogger(ListingAlertChecker.class);

    private final ListingAlertRepository alerts;
    private final AnnonceRepository annonces;
    private final AnnonceQualityService quality;
    private final PriceReferenceService prices;
    private final IntegrationFeedRepository feeds;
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
            AgentsService agents,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager,
            @Value("${atlas.listing-alerts.price-outlier-percent:40}") int outlierPercent) {
        this.alerts = alerts;
        this.annonces = annonces;
        this.quality = quality;
        this.prices = prices;
        this.feeds = feeds;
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
        reconcile(orgId, annonceId, annonce, running);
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
            reconcile(orgId, id, find(orgId, id), true);
        }
    }

    private void reconcile(String orgId, Long annonceId, Annonce annonce, boolean running) {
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
        for (ListingAlertKind kind : ListingAlertRules.ON_CHANGE) {
            Finding finding = found.get(kind);
            ListingAlert current = open.get(kind);
            if (finding == null) {
                if (current != null) {
                    current.fixed();
                }
            } else if (current != null) {
                if (!finding.signature().equals(current.getSignature())
                        || !ListingAlertRules.canonical(finding.detail())
                                .equals(ListingAlertRules.canonical(current.getDetail()))) {
                    current.refresh(finding);
                }
            } else if (!alerts.existsByOrgIdAndAnnonceIdAndKindAndStatusAndSignature(
                    orgId, annonceId, kind, ListingAlertStatus.IGNORED, finding.signature())) {
                alerts.save(ListingAlert.open(orgId, annonceId, finding));
            }
        }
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
