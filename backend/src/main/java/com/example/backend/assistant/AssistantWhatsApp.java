package com.example.backend.assistant;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.security.DossierScope;
import com.example.backend.service.OutboundMessageService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.service.TeamSettingsService;
import com.example.backend.service.WhatsAppSessionWindowService;
import com.example.backend.service.WhatsAppTemplateService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Atlas IA sur WhatsApp (étape 5c). Le numéro d'un membre n'est relié qu'une fois prouvé : il
 * envoie depuis son téléphone, au numéro WhatsApp de l'agence, le code affiché dans Atlas. Ensuite
 * ses messages sont des questions à Atlas IA, traitées avec les droits de son rôle (filtre
 * d'agence, « mes dossiers »), et ses pages programmées peuvent partir par WhatsApp : en entier
 * dans la fenêtre de 24 h, sinon par le modèle {@value #TEMPLATE} que l'agence fait approuver par
 * Meta, et en entier dès qu'il répond. Une carte d'action se confirme toujours dans Atlas.
 */
@Service
public class AssistantWhatsApp {

    private static final Logger log = LoggerFactory.getLogger(AssistantWhatsApp.class);

    public static final String TEMPLATE = "atlas_ia_page";
    static final String TEMPLATE_LANGUAGE = "fr";
    static final String TEMPLATE_TEXT =
            "Bonjour {{1}}, {{2}} est prêt dans Atlas IA : {{3}}. Ouvrir : {{4}} ou répondez à ce"
                    + " message pour le recevoir ici.";
    static final int CODE_MINUTES = 15;

    /** Une réponse WhatsApp tient en 4 096 caractères ; au-delà, la suite est dans Atlas. */
    static final int MAX_TEXT = 3_800;

    private static final Pattern CODE =
            Pattern.compile("^\\s*ATLAS\\s*(\\d{6})\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ACK =
            Pattern.compile(
                    "^\\s*(oui|ok|okay|d'accord|d’accord|merci|go|vas-y|envoie|envoyer|recevoir|"
                            + "👍|top|parfait)[\\s.!]*$",
                    Pattern.CASE_INSENSITIVE);
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Status(
            boolean agencyReady,
            String agencyNumber,
            boolean linked,
            String phone,
            boolean codePending,
            String templateStatus,
            boolean canPrepareTemplate) {}

    public record LinkCode(
            String code, LocalDateTime expiresAt, String agencyNumber, String link) {}

    private final AssistantWhatsAppLinkRepository links;
    private final AssistantWhatsAppEventRepository events;
    private final AssistantMessageRepository messages;
    private final AssistantConversationRepository conversations;
    private final WhatsAppProviderConfigRepository configs;
    private final OutboundMessageService outbound;
    private final WhatsAppSessionWindowService windows;
    private final WhatsAppTemplateService templates;
    private final TeamSettingsService teamSettings;
    private final TeamDirectoryService team;
    private final EntitlementService entitlements;
    private final SuspendedOrganizations suspended;
    private final EntityManager em;
    private final EntityManagerFactory emf;
    private final TransactionTemplate tx;
    private final AssistantService assistant;
    private final String publicBaseUrl;
    private Executor executor = Executors.newVirtualThreadPerTaskExecutor();

    public AssistantWhatsApp(
            AssistantWhatsAppLinkRepository links,
            AssistantWhatsAppEventRepository events,
            AssistantMessageRepository messages,
            AssistantConversationRepository conversations,
            WhatsAppProviderConfigRepository configs,
            OutboundMessageService outbound,
            WhatsAppSessionWindowService windows,
            WhatsAppTemplateService templates,
            TeamSettingsService teamSettings,
            TeamDirectoryService team,
            EntitlementService entitlements,
            SuspendedOrganizations suspended,
            EntityManager em,
            EntityManagerFactory emf,
            TransactionTemplate tx,
            AssistantService assistant,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.links = links;
        this.events = events;
        this.messages = messages;
        this.conversations = conversations;
        this.configs = configs;
        this.outbound = outbound;
        this.windows = windows;
        this.templates = templates;
        this.teamSettings = teamSettings;
        this.team = team;
        this.entitlements = entitlements;
        this.suspended = suspended;
        this.em = em;
        this.emf = emf;
        this.tx = tx;
        this.assistant = assistant;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Tests : traiter chaque question dans son propre fil, comme en vrai, et l'attendre. */
    void runInline() {
        this.executor =
                work -> {
                    try {
                        Thread.ofVirtual().start(work).join();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                };
    }

    // ------------------------------------------------------------------ écran

    public Status status() {
        String org = TenantContext.getOrgId();
        Optional<WhatsAppProviderConfig> config = agencyConfig(org);
        Optional<AssistantWhatsAppLink> link = links.findByOrgIdAndUserId(org, user());
        link.ifPresent(this::refreshIdentity);
        boolean linked =
                link.map(l -> l.getVerifiedAt() != null && l.getPhone() != null).orElse(false);
        boolean pending =
                link.map(
                                l ->
                                        l.getCodeHash() != null
                                                && l.getCodeExpiresAt() != null
                                                && l.getCodeExpiresAt()
                                                        .isAfter(LocalDateTime.now()))
                        .orElse(false);
        return new Status(
                config.isPresent(),
                config.map(WhatsAppProviderConfig::getDisplayPhoneNumber).orElse(null),
                linked,
                linked ? masked(link.get().getPhone()) : null,
                pending,
                templateStatus(org).orElse(null),
                AccessPolicy.currentRole() == AgencyRole.ADMIN);
    }

    /** Un code à envoyer depuis le téléphone, valable 15 minutes ; un nouveau remplace l'ancien. */
    public LinkCode startLink() {
        String org = TenantContext.getOrgId();
        WhatsAppProviderConfig config =
                agencyConfig(org)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT, "WHATSAPP_NOT_CONFIGURED"));
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        LocalDateTime expires = LocalDateTime.now().plusMinutes(CODE_MINUTES);
        tx.executeWithoutResult(
                s -> {
                    AssistantWhatsAppLink l =
                            links.findByOrgIdAndUserId(org, user())
                                    .orElseGet(AssistantWhatsAppLink::new);
                    l.setOrgId(org);
                    l.setUserId(user());
                    fillIdentity(l);
                    l.setCodeHash(hash(org, code));
                    l.setCodeExpiresAt(expires);
                    links.save(l);
                });
        String number = digits(config.getDisplayPhoneNumber());
        String link = number.isEmpty() ? null : "https://wa.me/" + number + "?text=ATLAS%20" + code;
        return new LinkCode(code, expires, config.getDisplayPhoneNumber(), link);
    }

    public void unlink() {
        String org = TenantContext.getOrgId();
        tx.executeWithoutResult(
                s -> links.findByOrgIdAndUserId(org, user()).ifPresent(links::delete));
    }

    /** L'administrateur prépare le modèle en brouillon ; il l'envoie à Meta depuis ses modèles. */
    public Status prepareTemplate() {
        if (AccessPolicy.currentRole() != AgencyRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
        String org = TenantContext.getOrgId();
        if (templateStatus(org).isEmpty()) {
            WhatsAppTemplate t = new WhatsAppTemplate();
            t.setName(TEMPLATE);
            t.setLanguage(TEMPLATE_LANGUAGE);
            t.setCategory(TemplateCategory.UTILITY);
            t.setDescription(
                    "Atlas IA : une page programmée (brief, visites, relances) est prête.");
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("type", "BODY");
            body.put("text", TEMPLATE_TEXT);
            body.put(
                    "example",
                    Map.of(
                            "body_text",
                            List.of(
                                    List.of(
                                            "Nadia",
                                            "votre brief du matin",
                                            "3 relances et 2 visites aujourd'hui",
                                            publicBaseUrl + "/pro/assistant"))));
            t.setComponents(new ArrayList<>(List.of(body)));
            templates.createTemplate(t);
        }
        return status();
    }

    // ------------------------------------------------------------------ réception

    /**
     * Message WhatsApp reçu par l'agence. Vrai s'il est pour Atlas IA (code de liaison, ou membre
     * relié) : il n'ouvre alors aucun dossier. Les questions sont traitées après la réponse à Meta.
     */
    public boolean onInbound(
            String orgId, String from, String providerMessageId, String type, String text) {
        List<String> variants = variants(from);
        if (orgId == null || variants.isEmpty()) {
            return false;
        }
        String phone = "+" + digits(from);
        Matcher code = CODE.matcher(text == null ? "" : text);
        if (code.matches() && verify(orgId, phone, code.group(1))) {
            windows.updateSessionWindow(orgId, phone, LocalDateTime.now());
            reply(
                    orgId,
                    phone,
                    "Votre WhatsApp est relié à Atlas IA. Posez vos questions ici, comme dans Atlas"
                            + " ; une carte d'action se confirme toujours dans Atlas. Pour délier ce"
                            + " numéro : page Programmées d'Atlas IA.",
                    "atlas-ia:" + orgId + ":" + providerMessageId);
            return true;
        }
        Optional<AssistantWhatsAppLink> link =
                links.findByOrgIdAndPhoneIn(orgId, variants).stream()
                        .filter(l -> l.getVerifiedAt() != null)
                        .findFirst();
        if (link.isEmpty()) {
            return false;
        }
        if (providerMessageId != null && events.existsByProviderMessageId(providerMessageId)) {
            return true;
        }
        AssistantWhatsAppEvent received = new AssistantWhatsAppEvent();
        received.setOrgId(orgId);
        received.setUserId(link.get().getUserId());
        received.setKind(AssistantWhatsAppEvent.RECU);
        received.setProviderMessageId(providerMessageId);
        try {
            tx.executeWithoutResult(s -> events.saveAndFlush(received));
        } catch (DataIntegrityViolationException e) {
            return true; // déjà reçu (Meta renvoie un message non acquitté)
        }
        windows.updateSessionWindow(orgId, link.get().getPhone(), LocalDateTime.now());
        Long linkId = link.get().getId();
        Long eventId = received.getId();
        boolean writtenText = "text".equals(type) && text != null && !text.isBlank();
        Runnable work = () -> answer(orgId, linkId, eventId, writtenText ? text.strip() : null);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            executor.execute(work);
                        }
                    });
        } else {
            executor.execute(work);
        }
        return true;
    }

    private boolean verify(String orgId, String phone, String code) {
        Boolean done =
                tx.execute(
                        s -> {
                            Optional<AssistantWhatsAppLink> pending =
                                    links.findByOrgIdAndCodeHash(orgId, hash(orgId, code));
                            if (pending.isEmpty()
                                    || pending.get().getCodeExpiresAt() == null
                                    || pending.get()
                                            .getCodeExpiresAt()
                                            .isBefore(LocalDateTime.now())) {
                                return false;
                            }
                            // Un numéro ne sert qu'un membre de l'agence.
                            for (AssistantWhatsAppLink other :
                                    links.findByOrgIdAndPhoneIn(orgId, variants(phone))) {
                                if (!other.getId().equals(pending.get().getId())) {
                                    other.setPhone(null);
                                    other.setVerifiedAt(null);
                                    links.saveAndFlush(other);
                                }
                            }
                            AssistantWhatsAppLink l = pending.get();
                            l.setPhone(phone);
                            l.setVerifiedAt(LocalDateTime.now());
                            l.setCodeHash(null);
                            l.setCodeExpiresAt(null);
                            links.saveAndFlush(l);
                            return true;
                        });
        return Boolean.TRUE.equals(done);
    }

    /** Pages en attente d'abord, puis la question, avec les droits du membre. */
    void answer(String orgId, Long linkId, Long eventId, String text) {
        try {
            Optional<AssistantWhatsAppLink> found = links.findById(linkId);
            if (found.isEmpty() || found.get().getPhone() == null) {
                return;
            }
            AssistantWhatsAppLink link = found.get();
            String phone = link.getPhone();
            Optional<String> role = currentRole(link);
            if (role.isEmpty()) {
                // Membre parti ou désactivé : le lien tombe, rien ne lui est répondu.
                tx.executeWithoutResult(s -> links.findById(linkId).ifPresent(links::delete));
                return;
            }
            if (suspended.isSuspended(orgId)
                    || !entitlements.isEnabled(orgId, Feature.MODULE_ASSISTANT)) {
                reply(
                        orgId,
                        phone,
                        "Atlas IA n'est pas disponible pour votre agence.",
                        "atlas-ia:" + orgId + ":off:" + eventId);
                return;
            }
            boolean sentPages = sendPendingPages(orgId, link);
            if (text == null) {
                if (!sentPages) {
                    reply(
                            orgId,
                            phone,
                            "Atlas IA lit les messages écrits sur WhatsApp. Pour un PDF ou une photo,"
                                    + " ouvrez Atlas : "
                                    + publicBaseUrl
                                    + "/pro/assistant",
                            "atlas-ia:" + orgId + ":type:" + eventId);
                }
                return;
            }
            if (sentPages && ACK.matcher(text).matches()) {
                return;
            }
            Long conversationId =
                    events.findFirstByOrgIdAndUserIdAndKindAndConversationIdNotNullAndCreatedAtAfterOrderByIdDesc(
                                    orgId,
                                    link.getUserId(),
                                    AssistantWhatsAppEvent.RECU,
                                    LocalDateTime.now().minusHours(12))
                            .map(AssistantWhatsAppEvent::getConversationId)
                            .orElse(null);
            String out;
            try {
                AssistantService.Reply r =
                        asMember(
                                orgId,
                                link.getUserId(),
                                role.get(),
                                () ->
                                        assistant.ask(
                                                conversationId, text, null, List.of(), List.of()));
                tx.executeWithoutResult(
                        s ->
                                events.findById(eventId)
                                        .ifPresent(
                                                e -> {
                                                    e.setConversationId(r.conversation().id());
                                                    events.save(e);
                                                }));
                out = forWhatsApp(r.answer().content());
                List<AssistantActions.ActionView> cards = r.answer().actions();
                if (cards != null && !cards.isEmpty()) {
                    out +=
                            "\n\n"
                                    + (cards.size() == 1
                                            ? "Une carte attend votre confirmation dans Atlas : "
                                            : cards.size()
                                                    + " cartes attendent votre confirmation dans Atlas : ")
                                    + publicBaseUrl
                                    + "/pro/assistant?conversation="
                                    + r.conversation().id();
                }
            } catch (ResponseStatusException e) {
                out = refusal(e);
            }
            reply(orgId, phone, out, "atlas-ia:" + orgId + ":" + eventId);
        } catch (RuntimeException e) {
            log.warn("Atlas IA WhatsApp : message {} non traité ({})", eventId, e.getMessage());
        }
    }

    private boolean sendPendingPages(String orgId, AssistantWhatsAppLink link) {
        List<AssistantWhatsAppEvent> pending =
                events.findByOrgIdAndUserIdAndKindAndCreatedAtAfterOrderByIdAsc(
                        orgId,
                        link.getUserId(),
                        AssistantWhatsAppEvent.PAGE_A_ENVOYER,
                        LocalDateTime.now().minusHours(24));
        boolean any = false;
        for (AssistantWhatsAppEvent e : pending) {
            Optional<String> page =
                    messages.findByConversationIdOrderByIdAsc(e.getConversationId()).stream()
                            .filter(m -> AssistantMessage.ASSISTANT.equals(m.getRole()))
                            .map(AssistantMessage::getContent)
                            .findFirst();
            if (page.isPresent()) {
                String title =
                        conversations
                                .findById(e.getConversationId())
                                .map(AssistantConversation::getTitle)
                                .orElse("Atlas IA");
                reply(
                        orgId,
                        link.getPhone(),
                        withTitle(title, page.get()),
                        "atlas-ia:" + orgId + ":page:" + e.getConversationId());
                any = true;
            }
            tx.executeWithoutResult(
                    s ->
                            events.findById(e.getId())
                                    .ifPresent(
                                            x -> {
                                                x.setKind(AssistantWhatsAppEvent.PAGE_ENVOYEE);
                                                events.save(x);
                                            }));
        }
        return any;
    }

    // ------------------------------------------------------------------ pages programmées

    /**
     * Page programmée prête : en entier si la fenêtre de 24 h est ouverte, sinon par le modèle
     * approuvé (la page suivra dès que la personne répond). Rien sans numéro relié ni modèle.
     *
     * @return vrai si un message est parti
     */
    public boolean sendPage(
            String orgId,
            String userId,
            Long conversationId,
            String title,
            String label,
            String summary,
            String text) {
        Optional<AssistantWhatsAppLink> link =
                links.findByOrgIdAndUserId(orgId, userId)
                        .filter(l -> l.getPhone() != null && l.getVerifiedAt() != null);
        if (link.isEmpty()) {
            return false;
        }
        String phone = link.get().getPhone();
        if (windows.isWithinSessionWindow(orgId, phone)) {
            reply(
                    orgId,
                    phone,
                    withTitle(title, text),
                    "atlas-ia:" + orgId + ":page:" + conversationId);
            return true;
        }
        String key = "atlas-ia:" + orgId + ":modele:" + conversationId;
        if (!templateUsable(orgId)) {
            return false;
        }
        String first = firstName(link.get().getUserName());
        String path = publicBaseUrl + "/pro/assistant?conversation=" + conversationId;
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("language", TEMPLATE_LANGUAGE);
        payload.put(
                "components",
                List.of(
                        Map.of(
                                "type",
                                "body",
                                "parameters",
                                List.of(
                                        param(first),
                                        param(label),
                                        param(oneLine(summary, 300)),
                                        param(path)))));
        payload.put(
                "body",
                "Bonjour "
                        + first
                        + ", "
                        + label
                        + " est prêt dans Atlas IA : "
                        + oneLine(summary, 300));
        try {
            inOrg(
                    orgId,
                    () ->
                            tx.execute(
                                    s -> {
                                        outbound.createOutboundMessage(
                                                null,
                                                MessageChannel.WHATSAPP,
                                                phone,
                                                TEMPLATE,
                                                null,
                                                payload,
                                                key,
                                                ConsentementType.TRANSACTIONNEL);
                                        AssistantWhatsAppEvent e = new AssistantWhatsAppEvent();
                                        e.setOrgId(orgId);
                                        e.setUserId(userId);
                                        e.setKind(AssistantWhatsAppEvent.PAGE_A_ENVOYER);
                                        e.setConversationId(conversationId);
                                        return events.save(e);
                                    }));
            return true;
        } catch (RuntimeException e) {
            log.warn(
                    "Atlas IA WhatsApp : page {} non annoncée ({})",
                    conversationId,
                    e.getMessage());
            return false;
        }
    }

    /** Le membre a-t-il un numéro relié ? */
    public boolean linked(String orgId, String userId) {
        return links.findByOrgIdAndUserId(orgId, userId)
                .map(l -> l.getPhone() != null && l.getVerifiedAt() != null)
                .orElse(false);
    }

    // ------------------------------------------------------------------ outils

    /**
     * Exécute {@code work} comme une requête du membre : agence, rôle, filtre d'agence et « mes
     * dossiers » sur une session ouverte pour l'occasion (le fil d'un message WhatsApp n'en a pas).
     */
    <T> T asMember(String orgId, String userId, String role, Supplier<T> work) {
        EntityManager session = emf.createEntityManager();
        TransactionSynchronizationManager.bindResource(emf, new EntityManagerHolder(session));
        try {
            TenantContext.setOrgId(orgId);
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            if (!"ADMIN".equals(role)) {
                authorities.add(new SimpleGrantedAuthority("ROLE_PRO"));
            }
            SecurityContextHolder.setContext(
                    new SecurityContextImpl(
                            new UsernamePasswordAuthenticationToken(userId, null, authorities)));
            Session hibernate = session.unwrap(Session.class);
            hibernate.enableFilter("orgIdFilter").setParameter("orgId", orgId);
            if ("AGENT".equals(role) && teamSettings.restrictAgents(orgId)) {
                hibernate
                        .enableFilter(DossierScope.FILTER)
                        .setParameter(DossierScope.PARAM, userId);
                DossierScope.enter(userId);
            }
            return work.get();
        } finally {
            DossierScope.clear();
            SecurityContextHolder.clearContext();
            TenantContext.clear();
            TransactionSynchronizationManager.unbindResource(emf);
            session.close();
        }
    }

    /** Rôle d'agence actuel du membre ; vide s'il a quitté l'agence ou si son compte est coupé. */
    private Optional<String> currentRole(AssistantWhatsAppLink link) {
        String saved = link.getAgencyRole();
        try {
            TeamDirectoryService.Team t = team.team(link.getOrgId());
            if (t.authoritative()) {
                return t.find(link.getUserId())
                        .filter(m -> m.enabled())
                        .map(m -> role(m.role(), saved));
            }
        } catch (RuntimeException e) {
            log.debug("Annuaire de l'agence illisible ({}), rôle enregistré gardé", e.getMessage());
        }
        return Optional.ofNullable(role(saved, null));
    }

    private static String role(String value, String fallback) {
        String v = value == null ? fallback : value.toUpperCase(Locale.ROOT);
        if (v == null) {
            return null;
        }
        return switch (v) {
            case "ADMIN", "MANAGER", "AGENT" -> v;
            case "PRO" -> "AGENT";
            default -> fallback == null ? null : role(fallback, null);
        };
    }

    private void refreshIdentity(AssistantWhatsAppLink l) {
        String role = agencyRole();
        String name = CurrentUser.displayName().orElse(null);
        if (role != null
                && (!role.equals(l.getAgencyRole())
                        || (name != null && !name.equals(l.getUserName())))) {
            tx.executeWithoutResult(
                    s ->
                            links.findById(l.getId())
                                    .ifPresent(
                                            x -> {
                                                fillIdentity(x);
                                                links.save(x);
                                            }));
        }
    }

    private static void fillIdentity(AssistantWhatsAppLink l) {
        String role = agencyRole();
        if (role == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AGENCY_ROLE_REQUIRED");
        }
        l.setAgencyRole(role);
        l.setUserName(CurrentUser.displayName().orElse(null));
    }

    private static String agencyRole() {
        AgencyRole r = AccessPolicy.currentRole();
        if (r == AgencyRole.ADMIN || r == AgencyRole.MANAGER || r == AgencyRole.AGENT) {
            return r.name();
        }
        return null;
    }

    private void reply(String orgId, String phone, String text, String key) {
        try {
            inOrg(
                    orgId,
                    () ->
                            tx.execute(
                                    s ->
                                            outbound.createOutboundMessage(
                                                    null,
                                                    MessageChannel.WHATSAPP,
                                                    phone,
                                                    null,
                                                    null,
                                                    Map.of("body", cut(text)),
                                                    key,
                                                    ConsentementType.TRANSACTIONNEL)));
        } catch (RuntimeException e) {
            log.warn("Atlas IA WhatsApp : réponse non envoyée ({})", e.getMessage());
        }
    }

    private <T> T inOrg(String orgId, Supplier<T> work) {
        String previous = TenantContext.getOrgId();
        TenantContext.setOrgId(orgId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                TenantContext.clear();
            } else {
                TenantContext.setOrgId(previous);
            }
        }
    }

    private Optional<WhatsAppProviderConfig> agencyConfig(String org) {
        return configs.findByOrgId(org).filter(c -> !Boolean.FALSE.equals(c.isEnabled()));
    }

    private Optional<String> templateStatus(String org) {
        List<?> rows =
                em.createQuery(
                                "select t.status from WhatsAppTemplate t where t.orgId = :o and t.name"
                                        + " = :n and t.language = :l")
                        .setParameter("o", org)
                        .setParameter("n", TEMPLATE)
                        .setParameter("l", TEMPLATE_LANGUAGE)
                        .getResultList();
        return rows.stream().findFirst().map(s -> String.valueOf(s));
    }

    private boolean templateUsable(String org) {
        return templateStatus(org)
                .map(s -> s.equals("APPROVED") || s.equals("ACTIVE"))
                .orElse(false);
    }

    private static String refusal(ResponseStatusException e) {
        String code = e.getReason() == null ? "" : e.getReason();
        if (e.getStatusCode().value() == 429 || code.equals("ASSISTANT_QUOTA_REACHED")) {
            return "Votre agence a utilisé tous les messages d'Atlas IA de ce mois.";
        }
        if (e.getStatusCode().value() == 503) {
            return "Atlas IA ne répond pas pour le moment. Réessayez dans un instant.";
        }
        return "La question n'a pas pu être traitée. Posez-la dans Atlas.";
    }

    /** Markdown de l'assistant vers WhatsApp : *gras*, liens en adresse complète. */
    String forWhatsApp(String text) {
        String t = text == null ? "" : text;
        t = t.replaceAll("\\*\\*([^*]+)\\*\\*", "*$1*");
        t =
                t.replaceAll(
                        "\\[([^\\]]+)\\]\\((/pro/[^)\\s]*)\\)",
                        "$1 (" + Matcher.quoteReplacement(publicBaseUrl) + "$2)");
        t = t.replaceAll("(?m)^\\s*[-•]\\s+", "• ");
        return t.strip();
    }

    private String withTitle(String title, String text) {
        return "*" + oneLine(title, 120) + "*\n\n" + forWhatsApp(text);
    }

    private String cut(String text) {
        if (text.length() <= MAX_TEXT) {
            return text;
        }
        return text.substring(0, MAX_TEXT)
                + "…\n\nLa suite dans Atlas : "
                + publicBaseUrl
                + "/pro/assistant";
    }

    private static Map<String, Object> param(String value) {
        return Map.of("type", "text", "text", value);
    }

    /** Un paramètre de modèle Meta : une ligne, sans tabulation ni suite d'espaces. */
    static String oneLine(String s, int max) {
        String t =
                s == null ? "" : s.replace("**", "").replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        t = t.replaceAll("\\s+", " ").trim();
        if (t.isEmpty()) {
            t = "à lire";
        }
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    private static String firstName(String name) {
        if (name == null || name.isBlank() || name.contains("@")) {
            return "à vous";
        }
        return name.trim().split("\\s+")[0];
    }

    static String masked(String phone) {
        String d = digits(phone);
        if (d.length() < 6) {
            return phone;
        }
        return "+"
                + d.substring(0, 3)
                + " ••• •• "
                + d.substring(d.length() - 4, d.length() - 2)
                + " "
                + d.substring(d.length() - 2);
    }

    static String digits(String s) {
        return s == null ? "" : s.replaceAll("[^0-9]", "");
    }

    static List<String> variants(String phone) {
        String d = digits(phone);
        if (d.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        out.add("+" + d);
        if (d.startsWith("212") && d.length() == 12) {
            out.add("+212" + d.substring(3));
        } else if (d.startsWith("0") && d.length() == 10) {
            out.add("+212" + d.substring(1));
        }
        return List.copyOf(out);
    }

    private static String hash(String org, String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of()
                    .formatHex(md.digest((org + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String user() {
        return CurrentUser.id()
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.FORBIDDEN, "USER_REQUIRED"));
    }
}
