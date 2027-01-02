package com.example.backend.portal;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.OutboundMessageProvider;
import com.example.backend.service.ProviderSendResult;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Alertes WhatsApp du portail, sans compte. La personne laisse son numéro et ses critères avec un
 * consentement explicite (loi 09-08) ; Atlas lui écrit quand de nouvelles annonces publiées
 * correspondent, au plus une fois par jour et par alerte, avec un lien pour voir ou arrêter
 * l'alerte. Répondre STOP sur WhatsApp arrête toutes les alertes du numéro.
 *
 * <p>Seul le canal accepté est utilisé (WhatsApp, modèle « utilitaire » approuvé par Meta) : pas de
 * repli SMS ni e-mail. En développement ({@code atlas.portal.alerts.log-links=true}), le message
 * est écrit dans les journaux à défaut de fournisseur.
 */
@Service
public class PortalAlertService {

    private static final Logger log = LoggerFactory.getLogger(PortalAlertService.class);

    /** Version du texte de consentement affiché sur le portail ; le texte exact est conservé. */
    public static final String CONSENT_TEXT =
            "J'accepte qu'Atlas Immobilier utilise mon numéro pour m'envoyer sur WhatsApp les"
                    + " nouvelles annonces correspondant à ces critères, au plus une fois par jour."
                    + " Je peux arrêter à tout moment en répondant STOP ou depuis le lien reçu."
                    + " Mes données ne sont pas transmises aux agences. Loi 09-08 : droits"
                    + " d'accès, de rectification et d'opposition auprès d'Atlas Immobilier.";

    static final int MAX_ACTIVE_PER_PHONE = 5;
    static final int MIN_HOURS_BETWEEN_MESSAGES = 20;
    static final int MAX_LISTED = 3;
    public static final Set<String> STOP_WORDS =
            Set.of("STOP", "ARRET", "ARRÊT", "STOPPER", "DESABONNER", "DÉSABONNER", "توقف");

    public record Criteria(
            String city,
            String transaction,
            String district,
            String category,
            BigDecimal priceMin,
            BigDecimal priceMax,
            Double surfaceMin,
            Integer rooms) {}

    public record CreateRequest(String phone, Criteria criteria, Boolean consent, String locale) {}

    /** Vue publique d'une alerte (lien de gestion) : numéro masqué. */
    public record AlertView(
            String token,
            String phone,
            Criteria criteria,
            String status,
            LocalDateTime createdAt,
            LocalDateTime lastSentAt,
            int sentCount) {}

    private final PortalAlertRepository alerts;
    private final AnnonceService annonces;
    private final OrgScope orgScope;
    private final List<OutboundMessageProvider> providers;
    private final String platformOrgId;
    private final String template;
    private final String language;
    private final String publicBaseUrl;
    private final boolean logLinks;

    public PortalAlertService(
            PortalAlertRepository alerts,
            AnnonceService annonces,
            OrgScope orgScope,
            List<OutboundMessageProvider> providers,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId,
            @Value("${atlas.portal.alerts.whatsapp-template:}") String template,
            @Value("${atlas.portal.alerts.whatsapp-language:fr}") String language,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl,
            @Value("${atlas.portal.alerts.log-links:${atlas.owner.alerts.log-links:false}}")
                    boolean logLinks) {
        this.alerts = alerts;
        this.annonces = annonces;
        this.orgScope = orgScope;
        this.providers = providers;
        this.platformOrgId = platformOrgId;
        this.template = template;
        this.language = language;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
        this.logLinks = logLinks;
    }

    // ---------------------------------------------------------------- portail

    @Transactional
    public AlertView create(CreateRequest in) {
        if (in == null || !Boolean.TRUE.equals(in.consent())) {
            throw bad("CONSENT_REQUIRED: cochez l'accord pour recevoir les alertes WhatsApp.");
        }
        String phone =
                PhoneNumbers.normalize(in.phone())
                        .orElseThrow(() -> bad("PHONE_INVALID: numéro WhatsApp invalide."));
        Criteria c = clean(in.criteria());
        List<PortalAlertEntity> active =
                alerts.findByPhoneAndStatus(phone, PortalAlertEntity.ACTIVE);
        Map<String, Object> asMap = toMap(c);
        Criteria same = fromMap(asMap);
        for (PortalAlertEntity a : active) {
            if (same.equals(fromMap(a.getCriteria()))) {
                return view(a); // même recherche déjà suivie : rien à créer
            }
        }
        if (active.size() >= MAX_ACTIVE_PER_PHONE) {
            throw bad(
                    "TOO_MANY_ALERTS: ce numéro suit déjà "
                            + MAX_ACTIVE_PER_PHONE
                            + " recherches. Arrêtez-en une avant d'en créer une autre.");
        }
        PortalAlertEntity a = new PortalAlertEntity();
        a.setToken(UUID.randomUUID().toString());
        a.setPhone(phone);
        a.setLocale("ar".equals(in.locale()) ? "ar" : "fr");
        a.setCriteria(asMap);
        a.setStatus(PortalAlertEntity.ACTIVE);
        a.setConsentText(CONSENT_TEXT);
        a.setConsentAt(LocalDateTime.now());
        // Les annonces déjà en ligne ne déclenchent rien : seules les suivantes comptent.
        a.setLastAnnonceId(latestMatchingId(c));
        a.setSentCount(0);
        alerts.save(a);
        send(
                a,
                "Votre alerte Atlas est active : "
                        + describe(c)
                        + ". Vous recevrez les nouvelles annonces ici. Répondez STOP pour arrêter.");
        return view(a);
    }

    @Transactional(readOnly = true)
    public AlertView get(String token) {
        return view(find(token));
    }

    @Transactional
    public AlertView stop(String token) {
        PortalAlertEntity a = find(token);
        if (PortalAlertEntity.ACTIVE.equals(a.getStatus())) {
            stop(a, "LINK");
        }
        return view(a);
    }

    /**
     * Réponse WhatsApp : un mot d'arrêt arrête toutes les alertes actives du numéro. Renvoie le
     * nombre d'alertes arrêtées (0 si le message n'est pas un mot d'arrêt).
     */
    @Transactional
    public int onInboundWhatsApp(String from, String text) {
        if (text == null || !STOP_WORDS.contains(text.trim().toUpperCase(Locale.ROOT))) {
            return 0;
        }
        String phone =
                PhoneNumbers.normalize(from.startsWith("+") ? from : "+" + from).orElse(null);
        if (phone == null) {
            return 0;
        }
        List<PortalAlertEntity> active =
                alerts.findByPhoneAndStatus(phone, PortalAlertEntity.ACTIVE);
        active.forEach(a -> stop(a, "STOP"));
        return active.size();
    }

    // ---------------------------------------------------------------- envoi périodique

    @Scheduled(cron = "${atlas.portal.alerts.cron:0 7 8-21 * * *}")
    public void dispatchScheduled() {
        try {
            dispatch(LocalDateTime.now());
        } catch (RuntimeException e) {
            log.warn("Envoi des alertes du portail interrompu : {}", e.getMessage());
        }
    }

    /** Envoie une alerte par recherche qui a de nouvelles annonces ; renvoie le nombre d'envois. */
    @Transactional
    public int dispatch(LocalDateTime now) {
        int sent = 0;
        for (PortalAlertEntity a : alerts.findByStatus(PortalAlertEntity.ACTIVE)) {
            if (a.getLastSentAt() != null
                    && a.getLastSentAt().isAfter(now.minusHours(MIN_HOURS_BETWEEN_MESSAGES))) {
                continue;
            }
            Criteria c = fromMap(a.getCriteria());
            List<Annonce> fresh = newMatches(c, a.getLastAnnonceId());
            if (fresh.isEmpty()) {
                continue;
            }
            a.setLastAnnonceId(fresh.get(0).getId());
            a.setLastSentAt(now);
            a.setSentCount(a.getSentCount() + 1);
            send(a, listingText(c, fresh));
            sent++;
        }
        return sent;
    }

    List<Annonce> newMatches(Criteria c, Long afterId) {
        return orgScope.unfiltered(
                () ->
                        annonces
                                .findAll(
                                        AnnonceStatus.PUBLISHED,
                                        null,
                                        c.city(),
                                        c.transaction(),
                                        PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "id")),
                                        true,
                                        filters(c))
                                .getContent()
                                .stream()
                                .filter(x -> afterId == null || x.getId() > afterId)
                                .toList());
    }

    private Long latestMatchingId(Criteria c) {
        List<Annonce> all = newMatches(c, null);
        return all.isEmpty() ? 0L : all.get(0).getId();
    }

    private static AnnonceService.PortalFilters filters(Criteria c) {
        return new AnnonceService.PortalFilters(
                c.priceMin(),
                c.priceMax(),
                c.surfaceMin(),
                null,
                c.rooms(),
                c.category(),
                c.district());
    }

    // ---------------------------------------------------------------- textes

    static String describe(Criteria c) {
        List<String> parts = new ArrayList<>();
        String what = c.category() != null ? c.category() : "Bien";
        parts.add(what + ("RENT".equals(c.transaction()) ? " à louer" : " à vendre"));
        parts.add(c.district() != null ? c.district() + ", " + c.city() : c.city());
        if (c.rooms() != null) {
            parts.add(c.rooms() + (c.rooms() >= 4 ? " pièces et plus" : " pièces"));
        }
        if (c.priceMax() != null) {
            parts.add("jusqu'à " + mad(c.priceMax()));
        }
        if (c.surfaceMin() != null) {
            parts.add("dès " + Math.round(c.surfaceMin()) + " m²");
        }
        return String.join(", ", parts);
    }

    private String listingText(Criteria c, List<Annonce> fresh) {
        StringBuilder sb = new StringBuilder();
        sb.append(fresh.size() == 1 ? "1 nouvelle annonce" : fresh.size() + " nouvelles annonces")
                .append(" pour « ")
                .append(describe(c))
                .append(" » : ");
        List<String> items = new ArrayList<>();
        for (Annonce x : fresh.subList(0, Math.min(MAX_LISTED, fresh.size()))) {
            items.add(
                    x.getTitle()
                            + (x.getPrice() != null ? ", " + mad(x.getPrice()) : "")
                            + " "
                            + publicBaseUrl
                            + "/annonces/"
                            + x.getId());
        }
        sb.append(String.join(" ; ", items));
        if (fresh.size() > MAX_LISTED) {
            sb.append(" ; et ").append(fresh.size() - MAX_LISTED).append(" autre(s)");
        }
        return sb.append('.').toString();
    }

    private static String mad(BigDecimal amount) {
        NumberFormat f = NumberFormat.getIntegerInstance(Locale.FRANCE);
        return f.format(amount).replace(' ', ' ').replace(' ', ' ') + " MAD";
    }

    // ---------------------------------------------------------------- envoi

    /**
     * WhatsApp seulement (le canal accepté) ; en développement, le message va dans les journaux.
     */
    boolean send(PortalAlertEntity a, String text) {
        String link = publicBaseUrl + "/alertes/" + a.getToken();
        if (!template.isBlank()) {
            OutboundMessageEntity m = new OutboundMessageEntity();
            m.setOrgId(platformOrgId);
            m.setChannel(MessageChannel.WHATSAPP);
            m.setTo(a.getPhone());
            m.setTemplateCode(template);
            // Modèle : le texte dans le corps, le jeton à la fin de l'URL du bouton « Gérer ».
            m.setPayloadJson(
                    Map.of(
                            "language",
                            language,
                            "components",
                            List.of(
                                    Map.of("type", "body", "parameters", List.of(param(text))),
                                    Map.of(
                                            "type",
                                            "button",
                                            "sub_type",
                                            "url",
                                            "index",
                                            "0",
                                            "parameters",
                                            List.of(param(a.getToken()))))));
            for (OutboundMessageProvider provider : providers) {
                if (!provider.supports(MessageChannel.WHATSAPP.name())) {
                    continue;
                }
                try {
                    ProviderSendResult r = provider.send(m);
                    if (r.isSuccess()) {
                        return true;
                    }
                    log.warn("Alerte du portail refusée : {}", r.getErrorCode());
                } catch (RuntimeException e) {
                    log.warn("Alerte du portail en échec : {}", e.getMessage());
                }
            }
        }
        if (logLinks) {
            log.warn(
                    "Alerte du portail (développement, aucun fournisseur) pour {} : {} — {}",
                    PhoneNumbers.mask(a.getPhone()),
                    text,
                    link);
            return true;
        }
        log.warn("Alerte du portail non envoyée à {}", PhoneNumbers.mask(a.getPhone()));
        return false;
    }

    private static Map<String, Object> param(String value) {
        return Map.of("type", "text", "text", value);
    }

    // ---------------------------------------------------------------- outils

    private void stop(PortalAlertEntity a, String reason) {
        a.setStatus(PortalAlertEntity.STOPPED);
        a.setStoppedAt(LocalDateTime.now());
        a.setStopReason(reason);
        alerts.save(a);
    }

    private PortalAlertEntity find(String token) {
        return alerts.findByToken(token)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Alerte introuvable"));
    }

    private static AlertView view(PortalAlertEntity a) {
        return new AlertView(
                a.getToken(),
                PhoneNumbers.mask(a.getPhone()),
                fromMap(a.getCriteria()),
                a.getStatus(),
                a.getCreatedAt(),
                a.getLastSentAt(),
                a.getSentCount());
    }

    static Criteria clean(Criteria c) {
        if (c == null || blank(c.city())) {
            throw bad("CITY_REQUIRED: choisissez une ville.");
        }
        String tx =
                c.transaction() == null ? "SALE" : c.transaction().trim().toUpperCase(Locale.ROOT);
        if (!tx.equals("SALE") && !tx.equals("RENT")) {
            throw bad("TRANSACTION_INVALID: achat ou location.");
        }
        return new Criteria(
                c.city().trim(),
                tx,
                blank(c.district()) ? null : c.district().trim(),
                blank(c.category()) ? null : c.category().trim(),
                positive(c.priceMin()),
                positive(c.priceMax()),
                c.surfaceMin() != null && c.surfaceMin() > 0 ? c.surfaceMin() : null,
                c.rooms() != null && c.rooms() > 0 ? c.rooms() : null);
    }

    static Map<String, Object> toMap(Criteria c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("city", c.city());
        m.put("transaction", c.transaction());
        if (c.district() != null) m.put("district", c.district());
        if (c.category() != null) m.put("category", c.category());
        if (c.priceMin() != null) m.put("priceMin", c.priceMin().longValue());
        if (c.priceMax() != null) m.put("priceMax", c.priceMax().longValue());
        if (c.surfaceMin() != null) m.put("surfaceMin", c.surfaceMin().longValue());
        if (c.rooms() != null) m.put("rooms", c.rooms());
        return m;
    }

    static Criteria fromMap(Map<String, Object> m) {
        return new Criteria(
                str(m.get("city")),
                str(m.get("transaction")),
                str(m.get("district")),
                str(m.get("category")),
                dec(m.get("priceMin")),
                dec(m.get("priceMax")),
                m.get("surfaceMin") instanceof Number n ? n.doubleValue() : null,
                m.get("rooms") instanceof Number n ? n.intValue() : null);
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private static BigDecimal dec(Object o) {
        return o instanceof Number n ? BigDecimal.valueOf(n.longValue()) : null;
    }

    private static BigDecimal positive(BigDecimal v) {
        return v != null && v.signum() > 0 ? v : null;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
