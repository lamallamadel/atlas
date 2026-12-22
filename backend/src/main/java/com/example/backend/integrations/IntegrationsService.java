package com.example.backend.integrations;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Paramètres → Intégrations : état réel de chaque service, jamais « connecté » sans preuve.
 *
 * <ul>
 *   <li>WhatsApp Business : configuration de l'agence (posée par l'équipe Atlas), messages envoyés
 *       et reçus des 7 derniers jours, modèles de messages utilisés par Atlas.
 *   <li>Mubawab, Avito : flux XML des annonces publiées, à une adresse privée que l'agence donne au
 *       portail ; « actif » seulement si le portail l'a lue depuis moins de 48 h.
 *   <li>Agenda : adresse iCal privée des rendez-vous du membre, à laquelle Google Agenda, Outlook
 *       ou Apple Calendrier s'abonnent.
 * </ul>
 */
@Service
public class IntegrationsService {

    /** Au-delà, un flux lu une fois ne compte plus comme suivi par le portail. */
    static final long ACTIVE_HOURS = 48;

    /** Modèles WhatsApp utilisés par Atlas, avec ce qu'ils servent. */
    static final Map<String, String> TEMPLATES = new LinkedHashMap<>();

    static {
        TEMPLATES.put("lead_acknowledgement", "Accusé de réception d'un contact");
        TEMPLATES.put("visit_booking_confirmation", "Confirmation de visite réservée");
        TEMPLATES.put("closing_condition_reminder", "Rappel avant une échéance de signature");
        TEMPLATES.put("atlas_ia_page", "Atlas IA : brief, visites et relances par WhatsApp");
    }

    public record TemplateView(String name, String label, String status) {}

    public record WhatsAppView(
            String state,
            String phone,
            long sent7d,
            long failed7d,
            LocalDateTime lastSentAt,
            LocalDateTime lastReceivedAt,
            List<TemplateView> templates) {}

    public record FeedView(
            String kind,
            String state,
            String url,
            long listings,
            LocalDateTime lastFetchedAt,
            long fetchCount,
            boolean canManage) {}

    public record IntegrationsView(
            WhatsAppView whatsapp, FeedView mubawab, FeedView avito, FeedView calendar) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    private final IntegrationFeedRepository feeds;
    private final WhatsAppProviderConfigRepository whatsAppConfigs;
    private final AnnonceRepository annonces;
    private final EntityManager em;
    private final String publicBaseUrl;

    public IntegrationsService(
            IntegrationFeedRepository feeds,
            WhatsAppProviderConfigRepository whatsAppConfigs,
            AnnonceRepository annonces,
            EntityManager em,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.feeds = feeds;
        this.whatsAppConfigs = whatsAppConfigs;
        this.annonces = annonces;
        this.em = em;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Transactional(readOnly = true)
    public IntegrationsView status() {
        String orgId = TenantContext.getOrgId();
        boolean manager = AccessPolicy.isManagerOrAdmin();
        long listings = annonces.countByOrgIdAndStatus(orgId, AnnonceStatus.PUBLISHED);
        return new IntegrationsView(
                manager ? whatsapp(orgId) : null,
                portalFeed(orgId, Kind.MUBAWAB, listings, manager),
                portalFeed(orgId, Kind.AVITO, listings, manager),
                calendarFeed(orgId, requireUser()));
    }

    /** Crée l'adresse privée, ou la remplace : l'ancienne cesse aussitôt de fonctionner. */
    @Transactional
    public IntegrationsView renew(Kind kind) {
        IntegrationFeedEntity feed = find(kind).orElseGet(() -> newFeed(kind));
        feed.setToken(newToken());
        feed.setLastFetchedAt(null);
        feed.setFetchCount(0);
        feeds.save(feed);
        return status();
    }

    @Transactional
    public IntegrationsView disable(Kind kind) {
        find(kind).ifPresent(feeds::delete);
        return status();
    }

    // ── WhatsApp ──────────────────────────────────────────────────────────────

    private WhatsAppView whatsapp(String orgId) {
        WhatsAppProviderConfig config = whatsAppConfigs.findByOrgId(orgId).orElse(null);
        List<TemplateView> templates = templates(orgId);
        if (config == null) {
            return new WhatsAppView("NOT_CONFIGURED", null, 0, 0, null, null, templates);
        }
        LocalDateTime since = LocalDateTime.now().minusDays(7);
        long sent = countOutbound(orgId, since, false);
        long failed = countOutbound(orgId, since, true);
        LocalDateTime lastSent =
                em.createQuery(
                                "select max(o.sentAt) from OutboundMessageEntity o where o.orgId ="
                                        + " :org and o.channel ="
                                        + " com.example.backend.entity.enums.MessageChannel.WHATSAPP",
                                LocalDateTime.class)
                        .setParameter("org", orgId)
                        .getSingleResult();
        LocalDateTime lastReceived =
                em.createQuery(
                                "select max(m.timestamp) from MessageEntity m where m.orgId = :org"
                                        + " and m.channel ="
                                        + " com.example.backend.entity.enums.MessageChannel.WHATSAPP"
                                        + " and m.direction ="
                                        + " com.example.backend.entity.enums.MessageDirection.INBOUND",
                                LocalDateTime.class)
                        .setParameter("org", orgId)
                        .getSingleResult();
        String state;
        if (!Boolean.TRUE.equals(config.getEnabled())) {
            state = "DISABLED";
        } else if (failed > 0 && failed >= sent) {
            // Plus d'échecs que d'envois réussis sur 7 jours : quelque chose ne passe pas.
            state = "ERROR";
        } else {
            state = "CONNECTED";
        }
        return new WhatsAppView(
                state,
                config.getDisplayPhoneNumber() != null
                        ? config.getDisplayPhoneNumber()
                        : maskPhoneId(config.getPhoneNumberId()),
                sent,
                failed,
                lastSent,
                lastReceived,
                templates);
    }

    private long countOutbound(String orgId, LocalDateTime since, boolean failed) {
        return em.createQuery(
                        "select count(o) from OutboundMessageEntity o where o.orgId = :org and"
                                + " o.channel ="
                                + " com.example.backend.entity.enums.MessageChannel.WHATSAPP"
                                + " and o.createdAt >= :since and o.status "
                                + (failed ? "=" : "in")
                                + (failed
                                        ? " com.example.backend.entity.enums.OutboundMessageStatus.FAILED"
                                        : " (com.example.backend.entity.enums.OutboundMessageStatus.SENT,"
                                                + " com.example.backend.entity.enums.OutboundMessageStatus.DELIVERED)"),
                        Long.class)
                .setParameter("org", orgId)
                .setParameter("since", since)
                .getSingleResult();
    }

    /** Statut de chaque modèle : approuvé si une version l'est, sinon le plus avancé. */
    private List<TemplateView> templates(String orgId) {
        List<Object[]> rows =
                em.createQuery(
                                "select t.name, t.status from WhatsAppTemplate t where t.orgId ="
                                        + " :org and t.name in :names",
                                Object[].class)
                        .setParameter("org", orgId)
                        .setParameter("names", TEMPLATES.keySet())
                        .getResultList();
        Map<String, String> best = new LinkedHashMap<>();
        for (Object[] r : rows) {
            String name = (String) r[0];
            String status = String.valueOf(r[1]);
            best.merge(name, status, (a, b) -> rank(a) >= rank(b) ? a : b);
        }
        List<TemplateView> out = new ArrayList<>();
        TEMPLATES.forEach(
                (name, label) ->
                        out.add(new TemplateView(name, label, best.getOrDefault(name, "MISSING"))));
        return out;
    }

    private static int rank(String status) {
        return switch (status) {
            case "APPROVED", "ACTIVE" -> 4;
            case "PENDING" -> 3;
            case "DRAFT", "PAUSED", "INACTIVE" -> 2;
            case "REJECTED" -> 1;
            default -> 0;
        };
    }

    /** Identifiant du numéro chez Meta : seules les 4 dernières positions s'affichent. */
    static String maskPhoneId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String v = id.trim();
        return v.length() <= 4 ? v : "•••• " + v.substring(v.length() - 4);
    }

    // ── Flux ──────────────────────────────────────────────────────────────────

    private FeedView portalFeed(String orgId, Kind kind, long listings, boolean manager) {
        IntegrationFeedEntity feed =
                feeds.findFirstByOrgIdAndKindAndUserIdIsNull(orgId, kind).orElse(null);
        // L'adresse du flux est un secret de l'agence : seuls l'administrateur et les managers la
        // voient ; les agents voient l'état.
        return view(kind, feed, listings, manager, manager);
    }

    private FeedView calendarFeed(String orgId, String userId) {
        IntegrationFeedEntity feed =
                feeds.findFirstByOrgIdAndKindAndUserId(orgId, Kind.ICAL, userId).orElse(null);
        long upcoming =
                em.createQuery(
                                "select count(a) from AppointmentEntity a where a.orgId = :org and"
                                        + " a.assignedTo = :user and a.startTime >= :now and"
                                        + " a.status <>"
                                        + " com.example.backend.entity.enums.AppointmentStatus.CANCELLED",
                                Long.class)
                        .setParameter("org", orgId)
                        .setParameter("user", userId)
                        .setParameter("now", LocalDateTime.now())
                        .getSingleResult();
        return view(Kind.ICAL, feed, upcoming, true, true);
    }

    private FeedView view(
            Kind kind, IntegrationFeedEntity feed, long count, boolean canManage, boolean showUrl) {
        if (feed == null) {
            return new FeedView(kind.name(), "OFF", null, count, null, 0, canManage);
        }
        String state;
        if (feed.getLastFetchedAt() == null) {
            state = "WAITING";
        } else if (feed.getLastFetchedAt().isAfter(LocalDateTime.now().minusHours(ACTIVE_HOURS))) {
            state = "ACTIVE";
        } else {
            state = "STALE";
        }
        return new FeedView(
                kind.name(),
                state,
                showUrl ? url(feed) : null,
                count,
                feed.getLastFetchedAt(),
                feed.getFetchCount(),
                canManage);
    }

    String url(IntegrationFeedEntity feed) {
        return publicBaseUrl
                + "/api/v1/portal/feeds/"
                + feed.getToken()
                + (feed.getKind() == Kind.ICAL ? ".ics" : ".xml");
    }

    private java.util.Optional<IntegrationFeedEntity> find(Kind kind) {
        String orgId = TenantContext.getOrgId();
        if (kind == Kind.ICAL) {
            return feeds.findFirstByOrgIdAndKindAndUserId(orgId, kind, requireUser());
        }
        requireManager();
        return feeds.findFirstByOrgIdAndKindAndUserIdIsNull(orgId, kind);
    }

    private IntegrationFeedEntity newFeed(Kind kind) {
        IntegrationFeedEntity feed = new IntegrationFeedEntity();
        feed.setOrgId(TenantContext.getOrgId());
        feed.setKind(kind);
        if (kind == Kind.ICAL) {
            feed.setUserId(requireUser());
        }
        return feed;
    }

    private static void requireManager() {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Seuls l'administrateur et les managers gèrent la diffusion des annonces.");
        }
    }

    private static String requireUser() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Connexion"));
    }

    /** 32 octets aléatoires en base64url : 43 caractères, impossibles à deviner. */
    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
