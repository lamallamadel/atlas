package com.example.backend.listingalert;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AuditAction;
import com.example.backend.entity.enums.AuditEntityType;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.integrations.IntegrationFeedRepository;
import com.example.backend.listingalert.ListingAlertRules.Portal;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lecture des alertes de diffusion et geste « Ignorer » (SF-33, EX-AGT-102 et 104). Un agent lit et
 * ignore les alertes des annonces qu'il a créées ; le manager et l'administrateur, toutes.
 *
 * <p>Une alerte de flux ne tient à aucune annonce : elle est celle de l'agence, et seuls le manager
 * et l'administrateur la lisent et l'ignorent. La date de dernière lecture de chaque flux, elle, se
 * lit par tous : c'est tout ce qu'Atlas sait du portail (EX-AGT-105).
 */
@Service
public class ListingAlertService {

    static final int MAX_REASON = 300;
    static final int MAX_LISTED = 200;

    private final ListingAlertRepository alerts;
    private final AnnonceRepository annonces;
    private final AgentsService agents;
    private final AuditEventRepository audit;
    private final IntegrationFeedRepository feeds;
    private final OrganizationRepository organizations;

    public ListingAlertService(
            ListingAlertRepository alerts,
            AnnonceRepository annonces,
            AgentsService agents,
            AuditEventRepository audit,
            IntegrationFeedRepository feeds,
            OrganizationRepository organizations) {
        this.organizations = organizations;
        this.alerts = alerts;
        this.annonces = annonces;
        this.agents = agents;
        this.audit = audit;
        this.feeds = feeds;
    }

    /**
     * {@code running} : l'agent « Diffusion des annonces » travaille, donc les contrôles se font.
     * {@code readable} : faux quand un agent demande les alertes d'une annonce qui n'est pas la
     * sienne ; la liste est alors vide sans que cela veuille dire « rien à signaler ». {@code
     * feeds} : les flux de l'agence vers les portails, pour la liste de l'agence seulement.
     */
    public record View(
            boolean running, boolean readable, List<Item> alerts, List<FeedRead> feeds) {}

    /**
     * Flux de l'agence vers un portail. {@code lastFetchedAt} null : le portail ne l'a jamais lu.
     * {@code stale} : pas lu depuis 48 heures. Rien d'autre n'est su du portail.
     */
    public record FeedRead(String portal, LocalDateTime lastFetchedAt, boolean stale) {}

    /**
     * {@code annonceId}, {@code annonceTitle} et {@code annonceCreatedBy} sont null pour une alerte
     * de flux, qui porte alors {@code portal}.
     */
    public record Item(
            Long id,
            Long annonceId,
            String annonceTitle,
            String annonceCreatedBy,
            String portal,
            String kind,
            String severity,
            String status,
            Map<String, Object> detail,
            LocalDateTime detectedAt,
            String ignoreReason,
            LocalDateTime closedAt,
            String closedByName) {}

    public record IgnoreRequest(String reason) {}

    @Transactional(readOnly = true)
    public View list(String status, Long annonceId) {
        String orgId = TenantContext.getOrgId();
        boolean running = agents.running(orgId, AgentKey.SYNDICATION);
        ListingAlertStatus wanted = status(status);

        List<ListingAlert> found;
        if (annonceId != null) {
            Annonce annonce = annonce(orgId, annonceId);
            if (!mine(annonce)) {
                return new View(running, false, List.of(), List.of());
            }
            found =
                    alerts
                            .findByOrgIdAndAnnonceIdOrderByDetectedAtDescIdDesc(orgId, annonceId)
                            .stream()
                            .filter(a -> wanted == null || a.getStatus() == wanted)
                            .toList();
        } else if (wanted == null) {
            found =
                    alerts.findByOrgIdOrderByDetectedAtDescIdDesc(
                            orgId, PageRequest.of(0, MAX_LISTED));
        } else {
            found =
                    alerts.findByOrgIdAndStatusOrderByDetectedAtDescIdDesc(
                            orgId, wanted, PageRequest.of(0, MAX_LISTED));
        }

        Map<Long, Annonce> byId =
                annonces
                        .findAllById(
                                found.stream()
                                        .map(ListingAlert::getAnnonceId)
                                        .filter(Objects::nonNull)
                                        .distinct()
                                        .toList())
                        .stream()
                        .filter(a -> orgId.equals(a.getOrgId()))
                        .collect(Collectors.toMap(Annonce::getId, Function.identity()));
        boolean direction = AccessPolicy.currentRole() != AgencyRole.AGENT;
        List<Item> items =
                found.stream()
                        .filter(
                                a ->
                                        a.getAnnonceId() == null
                                                ? direction
                                                : byId.containsKey(a.getAnnonceId())
                                                        && mine(byId.get(a.getAnnonceId())))
                        .sorted(
                                Comparator.comparing(ListingAlert::getSeverity)
                                        .thenComparing(
                                                ListingAlert::getDetectedAt,
                                                Comparator.reverseOrder())
                                        .thenComparing(
                                                ListingAlert::getId, Comparator.reverseOrder()))
                        .map(a -> item(a, byId.get(a.getAnnonceId())))
                        .toList();
        return new View(running, true, items, annonceId == null ? feeds(orgId) : List.of());
    }

    private List<FeedRead> feeds(String orgId) {
        LocalDateTime now = LocalDateTime.now();
        List<FeedRead> out = new java.util.ArrayList<>();
        for (Portal portal : Portal.values()) {
            feeds.findFirstByOrgIdAndKindAndUserIdIsNull(orgId, Kind.valueOf(portal.name()))
                    .ifPresent(
                            f ->
                                    out.add(
                                            new FeedRead(
                                                    portal.name(),
                                                    f.getLastFetchedAt(),
                                                    ListingAlertRules.feedStale(
                                                                    new ListingAlertRules.Feed(
                                                                            portal,
                                                                            f.getCreatedAt(),
                                                                            f.getLastFetchedAt()),
                                                                    now)
                                                            .isPresent())));
        }
        return out;
    }

    /**
     * Ignore une alerte ouverte, avec un motif (EX-AGT-102). L'annonce n'est pas touchée. Rejouer
     * le geste sur une alerte déjà ignorée ne change rien.
     */
    @Transactional
    public void ignore(Long id, IgnoreRequest body) {
        String orgId = TenantContext.getOrgId();
        ListingAlert alert =
                alerts.findById(id)
                        .filter(a -> Objects.equals(orgId, a.getOrgId()))
                        .orElseThrow(ListingAlertService::notFound);
        if (alert.getAnnonceId() == null
                ? AccessPolicy.currentRole() == AgencyRole.AGENT
                : !mine(annonce(orgId, alert.getAnnonceId()))) {
            throw notFound();
        }
        String reason = body == null || body.reason() == null ? "" : body.reason().trim();
        if (reason.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "ALERT_REASON_REQUIRED: Indiquez un motif pour ignorer cette alerte.");
        }
        if (reason.length() > MAX_REASON) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "ALERT_REASON_TOO_LONG: Le motif tient en " + MAX_REASON + " caractères.");
        }
        if (alert.getStatus() == ListingAlertStatus.IGNORED) {
            return;
        }
        if (alert.getStatus() == ListingAlertStatus.FIXED) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "ALERT_ALREADY_CLOSED: La cause de cette alerte a disparu, elle est close.");
        }
        String userId = CurrentUser.id().orElse("unknown");
        String userName = CurrentUser.displayName().orElse(null);
        alert.ignored(reason, userId, userName);
        log(orgId, alert, reason, userId, userName);
    }

    private Annonce annonce(String orgId, Long annonceId) {
        return annonces.findById(annonceId)
                .filter(a -> Objects.equals(orgId, a.getOrgId()))
                .orElseThrow(ListingAlertService::notFound);
    }

    /**
     * Un agent n'a que les annonces qu'il a créées ; les autres rôles, toutes celles de l'agence.
     */
    private static boolean mine(Annonce annonce) {
        if (AccessPolicy.currentRole() != AgencyRole.AGENT) {
            return true;
        }
        return CurrentUser.id().map(id -> id.equals(annonce.getCreatedBy())).orElse(false);
    }

    private static ListingAlertStatus status(String value) {
        if (value == null || value.isBlank()) {
            return ListingAlertStatus.OPEN;
        }
        if ("ALL".equalsIgnoreCase(value.trim())) {
            return null;
        }
        try {
            return ListingAlertStatus.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_STATUS: statut attendu OPEN, FIXED, IGNORED ou ALL.");
        }
    }

    private static Item item(ListingAlert a, Annonce annonce) {
        return new Item(
                a.getId(),
                a.getAnnonceId(),
                annonce == null ? null : annonce.getTitle(),
                annonce == null ? null : annonce.getCreatedBy(),
                a.getPortal() == null ? null : a.getPortal().name(),
                a.getKind().name(),
                a.getSeverity().name(),
                a.getStatus().name(),
                a.getDetail(),
                a.getDetectedAt(),
                a.getIgnoreReason(),
                a.getClosedAt(),
                a.getClosedByName());
    }

    private void log(String orgId, ListingAlert alert, String reason, String userId, String name) {
        AuditEventEntity event = new AuditEventEntity();
        // Une alerte de flux n'a pas d'annonce : elle va au journal de l'agence, comme ses
        // réglages.
        boolean onFeed = alert.getAnnonceId() == null;
        event.setEntityType(onFeed ? AuditEntityType.ORGANIZATION : AuditEntityType.ANNONCE);
        event.setEntityId(
                onFeed
                        ? organizations.findByOrgId(orgId).map(OrganizationEntity::getId).orElse(0L)
                        : alert.getAnnonceId());
        event.setAction(AuditAction.UPDATED);
        event.setUserId(userId);
        event.setOrgId(orgId);
        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("listingAlert", alert.getId());
        diff.put("kind", alert.getKind().name());
        if (alert.getPortal() != null) {
            diff.put("portal", alert.getPortal().name());
        }
        diff.put("status", ListingAlertStatus.IGNORED.name());
        diff.put("reason", reason);
        if (name != null) {
            diff.put("by", name);
        }
        event.setDiff(diff);
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        audit.save(event);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Alerte introuvable.");
    }
}
