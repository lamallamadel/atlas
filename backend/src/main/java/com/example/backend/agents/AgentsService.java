package com.example.backend.agents;

import com.example.backend.ai.AiSettings;
import com.example.backend.assistant.AssistantSettings;
import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.PlanFeatures;
import com.example.backend.billing.SubscriptionAccess;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.FeatureDisabledException;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.AuditAction;
import com.example.backend.entity.enums.AuditEntityType;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.followup.FollowUpFigures;
import com.example.backend.listingalert.ListingAlertFigures;
import com.example.backend.messagequota.MessageQuotaService;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.portal.assistant.PortalAssistantDays;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.valuation.ValuationFigures;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Agents IA d'une agence (SF-33, UC-AGT1) : ce que l'administrateur a allumé, et l'état qui en
 * découle. Les réglages vivent dans la section {@code agents} de {@code
 * organization_settings.settings}, à côté de {@code ai} ; ils sont relus dans la base à chaque
 * appel, sans cache : éteindre vaut tout de suite.
 *
 * <p>Deux verrous se suivent. L'équipe Atlas ouvre le module de l'agent IA ({@link
 * AgentKey#feature()}, coupé par défaut) ; seul l'administrateur de l'agence l'allume ensuite
 * (R-AGT-23). Un agent IA allumé ne travaille que si rien ne l'arrête (suspension, lecture seule,
 * forfait) et si ses prérequis sont levés.
 */
@Service
public class AgentsService {

    static final String SECTION = "agents";

    static final int HISTORY_SIZE = 50;
    private static final int HISTORY_SCAN = 500;

    /** Ce que l'agence a réglé pour un agent IA ; rien de réglé = éteint. */
    record Stored(
            boolean enabled,
            boolean ai,
            Map<String, Object> settings,
            String changedAt,
            String changedBy,
            String changedByName) {

        static final Stored NONE = new Stored(false, false, Map.of(), null, null, null);
    }

    /** Un chiffre sur 7 jours ; {@code value} null = pas encore compté pour cet agent IA. */
    public record Figure(String code, Long value) {}

    /**
     * @param ai l'administrateur a demandé l'IA pour cet agent IA
     * @param blockers ce que l'agent IA attend, dans l'ordre où la carte le nomme
     * @param planRequired niveau qui inclut l'agent IA, quand {@link AgentBlocker#PLAN} est posé
     * @param todo éléments à traiter ; null = pas encore compté pour cet agent IA
     * @param preview l'agent IA peut être essayé depuis l'écran ({@link AgentPreviewService})
     * @param settings réglages propres à l'agent IA, valeurs par défaut comprises ; vide s'il n'en
     *     a pas encore
     */
    public record Card(
            AgentKey key,
            String name,
            AgentState state,
            boolean enabled,
            boolean ai,
            List<AgentBlocker> blockers,
            String planRequired,
            List<Figure> figures,
            Integer todo,
            String changedAt,
            String changedByName,
            boolean preview,
            Map<String, Object> settings) {}

    /**
     * Une ligne de l'historique d'un agent IA.
     *
     * @param change {@code SWITCHED_ON}, {@code SWITCHED_OFF}, {@code AI_ON}, {@code AI_OFF} ou
     *     {@code DAILY_CAP}, {@code ARABIC_ON}, {@code ARABIC_OFF}
     * @param by nom de l'auteur au moment du changement ; null s'il n'a pas été gardé
     * @param value nouvelle valeur d'un réglage ({@code DAILY_CAP}) ; null pour un interrupteur
     */
    public record HistoryEntry(String at, String change, String by, String value) {}

    /** Compteur du mois ; {@code limit} null = sans plafond d'Atlas. */
    public record Meter(long used, Integer limit) {}

    /**
     * @param plan niveau payé de l'agence ; null pendant l'essai ou pour un accès offert
     * @param messagesCounted au moins un canal passe par un compte d'Atlas : le quota s'applique
     */
    public record Consumption(
            String period,
            String plan,
            int seats,
            Meter aiRequests,
            Meter messages,
            boolean messagesCounted) {}

    /**
     * @param editable l'utilisateur est l'administrateur de l'agence : il allume, éteint et règle
     * @param support lecture par l'équipe Atlas, en accès support
     * @param atlasIa le module d'Atlas IA, l'assistant de l'espace Pro, est ouvert à l'agence
     */
    public record View(
            boolean editable,
            boolean support,
            boolean suspended,
            boolean readOnly,
            boolean aiQuotaReached,
            Consumption consumption,
            List<Card> agents,
            boolean atlasIa) {}

    /**
     * Champ absent = inchangé.
     *
     * @param settings réglages propres à l'agent IA ; seuls les réglages nommés changent
     */
    public record Change(Boolean enabled, Boolean ai, Map<String, Object> settings) {}

    /** Assistant du portail : conversations par jour, au plus, sur le domaine de l'agence. */
    public static final String DAILY_CAP = "dailyCap";

    public static final int DAILY_CAP_MIN = 10;
    public static final int DAILY_CAP_MAX = 2000;
    public static final int DAILY_CAP_DEFAULT = 200;

    /**
     * Assistant du portail : l'arabe est proposé sur le domaine de l'agence, en plus du français.
     */
    public static final String ARABIC = "arabic";

    /** Ce qui vaut pour toute l'agence, lu une fois par appel. */
    private record Agency(
            String orgId,
            boolean suspended,
            boolean readOnly,
            boolean trial,
            boolean aiAvailable,
            AssistantSettings.Usage aiUsage) {

        boolean aiQuotaReached() {
            return aiUsage.limit() != null && aiUsage.used() >= aiUsage.limit();
        }
    }

    private record Status(AgentState state, List<AgentBlocker> blockers) {}

    private static final Map<AgentKey, List<String>> FIGURES = new EnumMap<>(AgentKey.class);

    static {
        FIGURES.put(AgentKey.PORTAL, List.of("CONVERSATIONS", "HANDOFFS", "HANDOFF_VISITS"));
        FIGURES.put(
                AgentKey.FOLLOW_UP,
                List.of("PLANS_PROPOSED", "PLANS_VALIDATED", "PLANS_STOPPED_BY_REPLY"));
        FIGURES.put(
                AgentKey.VALUATION,
                List.of("VALUATIONS", "VALUATIONS_WITHOUT_FIGURE", "VALUATION_PDFS"));
        FIGURES.put(
                AgentKey.SYNDICATION, List.of("LISTINGS_CHECKED", "ALERTS_OPEN", "ALERTS_FIXED"));
    }

    private final OrganizationSettingsRepository settings;
    private final EntitlementService entitlements;
    private final AgencyPlan agencyPlan;
    private final SuspendedOrganizations suspended;
    private final SubscriptionService subscriptions;
    private final AiSettings aiSettings;
    private final AssistantSettings assistantSettings;
    private final MessageQuotaService messageQuota;
    private final WhatsAppProviderConfigRepository whatsapp;
    private final WhatsAppTemplateRepository templates;
    private final AuditEventRepository audit;
    private final OrganizationRepository organizations;
    private final PortalAssistantDays portalDays;
    private final ListingAlertFigures listingAlerts;
    private final ValuationFigures valuations;

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private AgentTrials trials;

    private final FollowUpFigures followUps;

    public AgentsService(
            OrganizationSettingsRepository settings,
            EntitlementService entitlements,
            AgencyPlan agencyPlan,
            SuspendedOrganizations suspended,
            SubscriptionService subscriptions,
            AiSettings aiSettings,
            AssistantSettings assistantSettings,
            MessageQuotaService messageQuota,
            WhatsAppProviderConfigRepository whatsapp,
            WhatsAppTemplateRepository templates,
            AuditEventRepository audit,
            OrganizationRepository organizations,
            PortalAssistantDays portalDays,
            ListingAlertFigures listingAlerts,
            ValuationFigures valuations,
            FollowUpFigures followUps) {
        this.followUps = followUps;
        this.portalDays = portalDays;
        this.listingAlerts = listingAlerts;
        this.valuations = valuations;
        this.settings = settings;
        this.entitlements = entitlements;
        this.agencyPlan = agencyPlan;
        this.suspended = suspended;
        this.subscriptions = subscriptions;
        this.aiSettings = aiSettings;
        this.assistantSettings = assistantSettings;
        this.messageQuota = messageQuota;
        this.whatsapp = whatsapp;
        this.templates = templates;
        this.audit = audit;
        this.organizations = organizations;
    }

    // ------------------------------------------------------------------ lecture

    /**
     * L'écran Agents IA : une carte par agent IA dont le module est ouvert. Aucun module ouvert :
     * 403 {@code FEATURE_DISABLED}, comme pour toute route d'un module coupé (EX-AGT-120).
     */
    @Transactional(readOnly = true)
    public View view() {
        String orgId = TenantContext.getOrgId();
        List<AgentKey> open = openAgents(orgId);
        if (open.isEmpty()) {
            throw new FeatureDisabledException(AgentKey.PORTAL.feature());
        }
        Agency agency = agency(orgId);
        Map<AgentKey, Stored> stored = stored(orgId);
        boolean support = CurrentUser.hasAnyRole("SUPER_ADMIN");
        return new View(
                AccessPolicy.isAdmin() && !support,
                support,
                agency.suspended(),
                agency.readOnly(),
                agency.aiQuotaReached(),
                consumption(orgId, agency),
                open.stream().map(k -> card(k, stored.get(k), agency)).toList(),
                entitlements.isEnabled(orgId, Feature.MODULE_ASSISTANT));
    }

    /** Agents IA dont le module est ouvert à l'agence, dans l'ordre de l'écran. */
    @Transactional(readOnly = true)
    public List<AgentKey> openAgents(String orgId) {
        return Arrays.stream(AgentKey.values())
                .filter(k -> entitlements.isSwitchedOn(orgId, k.feature()))
                .toList();
    }

    /**
     * L'agent IA travaille pour cette agence : module ouvert et dans son niveau, allumé par
     * l'administrateur, agence ni suspendue ni en lecture seule, prérequis levés (R-AGT-24). À
     * appeler avant tout envoi et toute réponse d'un agent IA.
     */
    @Transactional(readOnly = true)
    public boolean running(String orgId, AgentKey key) {
        if (orgId == null || orgId.isBlank() || !entitlements.isSwitchedOn(orgId, key.feature())) {
            return false;
        }
        Stored s = stored(orgId).get(key);
        // Lecture la moins chère d'abord : la plupart des agences n'ont rien allumé.
        return s.enabled() && status(key, s, agency(orgId)).state().running();
    }

    /**
     * L'agent IA peut appeler un modèle : il travaille, l'administrateur a demandé l'IA, l'agence a
     * accepté l'annexe IA et le quota d'IA du mois n'est pas atteint (EX-AGT-124). Pour
     * l'estimation du bien, l'agence n'est plus en essai (EX-AGT-128). Faux, l'agent IA continue
     * sans IA.
     */
    @Transactional(readOnly = true)
    public boolean aiAllowed(String orgId, AgentKey key) {
        if (orgId == null || orgId.isBlank() || !entitlements.isSwitchedOn(orgId, key.feature())) {
            return false;
        }
        Stored s = stored(orgId).get(key);
        return s.enabled() && s.ai() && status(key, s, agency(orgId)).state() == AgentState.ON;
    }

    /**
     * Conversations par jour, au plus, de l'assistant du portail sur le domaine de l'agence
     * (EX-AGT-040) : le réglage de son administrateur, {@value #DAILY_CAP_DEFAULT} sans réglage.
     */
    @Transactional(readOnly = true)
    public int portalDailyCap(String orgId) {
        return dailyCap(stored(orgId).get(AgentKey.PORTAL));
    }

    /**
     * L'assistant du portail parle aussi arabe sur le domaine de l'agence (EX-AGT-047) : le réglage
     * de son administrateur, oui sans réglage. Le français ne se retire pas.
     */
    @Transactional(readOnly = true)
    public boolean portalArabic(String orgId) {
        return arabic(stored(orgId).get(AgentKey.PORTAL));
    }

    private static boolean arabic(Stored s) {
        return !Boolean.FALSE.equals(s.settings().get(ARABIC));
    }

    private static int dailyCap(Stored s) {
        return s.settings().get(DAILY_CAP) instanceof Number n
                ? Math.min(Math.max(n.intValue(), DAILY_CAP_MIN), DAILY_CAP_MAX)
                : DAILY_CAP_DEFAULT;
    }

    /** Réglages propres à l'agent IA tels que l'écran les montre, valeurs par défaut comprises. */
    public Map<String, Object> followSettings(String org) {
        return stored(org).get(AgentKey.FOLLOW_UP).settings();
    }

    private static Map<String, Object> ownSettings(AgentKey key, Stored s) {
        if (key == AgentKey.FOLLOW_UP) return s.settings();
        if (key != AgentKey.PORTAL) {
            return Map.of();
        }
        Map<String, Object> own = new LinkedHashMap<>();
        own.put(DAILY_CAP, dailyCap(s));
        own.put(ARABIC, arabic(s));
        return own;
    }

    /**
     * Réglages après le changement demandé. 400 {@code AGENT_SETTINGS} pour un réglage que l'agent
     * IA n'a pas ou une valeur hors bornes ; rien n'est écrit.
     */
    private static Map<String, Object> settingsAfter(
            AgentKey key, Stored old, Map<String, Object> asked) {
        Map<String, Object> next = new LinkedHashMap<>(old.settings());
        if (asked == null) {
            return next;
        }
        for (Map.Entry<String, Object> e : asked.entrySet()) {
            if (key == AgentKey.FOLLOW_UP
                    && com.example.backend.followup.FollowSchedule.valid(
                            e.getKey(), e.getValue())) {
                next.put(e.getKey(), e.getValue());
                continue;
            }
            if (key != AgentKey.PORTAL
                    || !(DAILY_CAP.equals(e.getKey()) || ARABIC.equals(e.getKey()))) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "AGENT_SETTINGS: « "
                                + e.getKey()
                                + " » n'est pas un réglage de "
                                + key.label()
                                + ".");
            }
            Object v = e.getValue();
            if (ARABIC.equals(e.getKey())) {
                if (!(v instanceof Boolean)) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "AGENT_SETTINGS: « arabic » vaut true ou false.");
                }
                next.put(ARABIC, v);
                continue;
            }
            boolean whole =
                    (v instanceof Integer || v instanceof Long)
                            && ((Number) v).longValue() >= DAILY_CAP_MIN
                            && ((Number) v).longValue() <= DAILY_CAP_MAX;
            if (!whole) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "AGENT_SETTINGS: le nombre de conversations par jour va de "
                                + DAILY_CAP_MIN
                                + " à "
                                + DAILY_CAP_MAX
                                + ".");
            }
            next.put(DAILY_CAP, ((Number) v).intValue());
        }
        return next;
    }

    /**
     * L'agent IA d'une adresse, pour une agence à qui son module est ouvert : 404 {@code
     * AGENT_UNKNOWN}, 403 {@code FEATURE_DISABLED}.
     */
    AgentKey trialAgent(String orgId, String path) {
        AgentKey key = openAgent(orgId, path);
        var agency = agency(orgId);
        if (!stops(key, agency).isEmpty())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AGENT_BLOCKED");
        var usage = agency.aiUsage();
        if (usage.limit() != null && usage.used() + trials.size(key) > usage.limit())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "AI_QUOTA");
        return key;
    }

    AgentKey openAgent(String orgId, String path) {
        AgentKey key =
                AgentKey.fromPath(path)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "AGENT_UNKNOWN: cet agent IA n'existe pas."));
        if (!entitlements.isSwitchedOn(orgId, key.feature())) {
            throw new FeatureDisabledException(key.feature());
        }
        return key;
    }

    /**
     * Allumages, extinctions et réglages d'un agent IA, du plus récent au plus ancien (EX-AGT-010)
     * : les {@value #HISTORY_SIZE} derniers, lus dans le journal d'audit de l'agence.
     */
    @Transactional(readOnly = true)
    public List<HistoryEntry> history(String path) {
        String orgId = TenantContext.getOrgId();
        AgentKey key = openAgent(orgId, path);
        Long organization =
                organizations.findByOrgId(orgId).map(OrganizationEntity::getId).orElse(0L);
        // Le journal de l'organisation porte aussi ses autres réglages : on lit large, puis on
        // garde les lignes de cet agent IA.
        return audit
                .findByOrgIdAndEntityTypeAndEntityId(
                        orgId,
                        AuditEntityType.ORGANIZATION,
                        organization,
                        PageRequest.of(
                                0,
                                HISTORY_SCAN,
                                Sort.by(Sort.Direction.DESC, "createdAt")
                                        .and(Sort.by(Sort.Direction.DESC, "id"))))
                .stream()
                .filter(e -> e.getDiff() != null && key.name().equals(e.getDiff().get("agent")))
                .map(AgentsService::entry)
                .filter(Objects::nonNull)
                .limit(HISTORY_SIZE)
                .toList();
    }

    private static HistoryEntry entry(AuditEventEntity e) {
        Object field = e.getDiff().get("field");
        Object raw = e.getDiff().get("value");
        boolean on = Boolean.TRUE.equals(raw);
        String change;
        String value = null;
        if ("enabled".equals(field)) {
            change = on ? "SWITCHED_ON" : "SWITCHED_OFF";
        } else if ("ai".equals(field)) {
            change = on ? "AI_ON" : "AI_OFF";
        } else if (DAILY_CAP.equals(field) && raw instanceof Number n) {
            change = "DAILY_CAP";
            value = String.valueOf(n.longValue());
        } else if (ARABIC.equals(field)) {
            change = on ? "ARABIC_ON" : "ARABIC_OFF";
        } else {
            return null;
        }
        return new HistoryEntry(
                e.getCreatedAt() == null
                        ? null
                        : e.getCreatedAt().truncatedTo(ChronoUnit.SECONDS).toString(),
                change,
                text(e.getDiff().get("by")),
                value);
    }

    // ------------------------------------------------------------------ écriture

    /**
     * Allume, éteint un agent IA, ou son IA. Refus : 404 {@code AGENT_UNKNOWN} ; 403 {@code
     * FEATURE_DISABLED} si son module est coupé ; 403 {@code AGENT_ADMIN_ONLY} pour qui n'est pas
     * l'administrateur de l'agence, équipe Atlas comprise ; 400 {@code AGENT_SETTINGS} ; 409 {@code
     * AGENT_BLOCKED} quand l'agent IA ne peut pas être allumé (forfait, lecture seule, suspension).
     * Un refus n'écrit rien.
     *
     * <p>Un prérequis que l'agence lève elle-même (WhatsApp à relier, modèle à faire approuver) ne
     * refuse pas l'allumage : la décision est gardée et la carte passe En attente, pour que l'agent
     * IA démarre seul une fois le prérequis levé.
     */
    @Transactional
    public Card change(String path, Change change) {
        String orgId = TenantContext.getOrgId();
        AgentKey key = openAgent(orgId, path);
        requireAgencyAdmin();
        if (change == null
                || (change.enabled() == null
                        && change.ai() == null
                        && (change.settings() == null || change.settings().isEmpty()))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENT_SETTINGS: indiquez ce qui change, « enabled », « ai » ou"
                            + " « settings ».");
        }
        Stored old = stored(orgId).get(key);
        Map<String, Object> own = settingsAfter(key, old, change.settings());
        boolean capChanged =
                key == AgentKey.PORTAL
                        && own.containsKey(DAILY_CAP)
                        && !own.get(DAILY_CAP).equals(dailyCap(old));
        boolean enabled = change.enabled() == null ? old.enabled() : change.enabled();
        boolean ai = change.ai() == null ? old.ai() : change.ai();
        Agency agency = agency(orgId);
        // Seule la demande de l'IA exige l'essai : l'agent IA, lui, s'allume sans elle.
        if (ai && !old.ai() && !trials.passed(orgId, key))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "TRIAL_FAILED: corrigez les refus avant d’allumer l’IA.");
        if ((enabled && !old.enabled()) || (ai && !old.ai())) {
            List<AgentBlocker> stops = stops(key, agency);
            if (!stops.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "AGENT_BLOCKED: "
                                + key.label()
                                + " ne peut pas être allumé pour le moment ("
                                + stops.stream()
                                        .map(AgentBlocker::name)
                                        .collect(Collectors.joining(", "))
                                + ").");
            }
        }
        boolean arabicChanged =
                key == AgentKey.PORTAL
                        && own.containsKey(ARABIC)
                        && !own.get(ARABIC).equals(arabic(old));
        boolean scheduleChanged = key == AgentKey.FOLLOW_UP && !own.equals(old.settings());
        if (enabled == old.enabled()
                && ai == old.ai()
                && !capChanged
                && !arabicChanged
                && !scheduleChanged) {
            return card(key, old, agency);
        }
        Stored next =
                new Stored(
                        enabled,
                        ai,
                        capChanged || arabicChanged || scheduleChanged ? own : old.settings(),
                        LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                        CurrentUser.id().orElse("inconnu"),
                        CurrentUser.displayName().orElse(null));
        write(orgId, key, next);
        if (scheduleChanged)
            log(
                    orgId,
                    key,
                    AuditAction.UPDATE,
                    "schedule",
                    own.toString(),
                    "Calendrier de suivi modifié");
        if (enabled != old.enabled()) {
            log(
                    orgId,
                    key,
                    enabled ? AuditAction.ACTIVATE : AuditAction.DEACTIVATE,
                    "enabled",
                    enabled,
                    key.label() + (enabled ? " : agent IA allumé" : " : agent IA éteint"));
        }
        if (ai != old.ai()) {
            log(
                    orgId,
                    key,
                    AuditAction.UPDATE,
                    "ai",
                    ai,
                    key.label() + (ai ? " : IA allumée" : " : IA coupée"));
        }
        if (capChanged) {
            log(
                    orgId,
                    key,
                    AuditAction.UPDATE,
                    DAILY_CAP,
                    own.get(DAILY_CAP),
                    key.label()
                            + " : plafond du jour réglé à "
                            + own.get(DAILY_CAP)
                            + " conversations");
        }
        if (arabicChanged) {
            boolean spoken = Boolean.TRUE.equals(own.get(ARABIC));
            log(
                    orgId,
                    key,
                    AuditAction.UPDATE,
                    ARABIC,
                    spoken,
                    key.label()
                            + (spoken
                                    ? " : arabe proposé sur le domaine de l'agence"
                                    : " : arabe retiré du domaine de l'agence"));
        }
        return card(key, next, agency);
    }

    /** R-AGT-23 : ni le manager, ni l'équipe Atlas, même en accès support. */
    private static void requireAgencyAdmin() {
        if (!AccessPolicy.isAdmin() || CurrentUser.hasAnyRole("SUPER_ADMIN")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "AGENT_ADMIN_ONLY: seul l'administrateur de l'agence allume, éteint et règle"
                            + " un agent IA.");
        }
    }

    // ------------------------------------------------------------------ état

    private Agency agency(String orgId) {
        SubscriptionAccess access = subscriptions.access(orgId);
        return new Agency(
                orgId,
                suspended.isSuspended(orgId),
                !access.canWrite(),
                access.state() == SubscriptionAccess.State.TRIAL,
                aiSettings.available(orgId),
                assistantSettings.usage(orgId));
    }

    /** Ce qui met l'agent IA à l'arrêt quoi que l'agence ait réglé. */
    private List<AgentBlocker> stops(AgentKey key, Agency agency) {
        List<AgentBlocker> stops = new ArrayList<>();
        if (agency.suspended()) {
            stops.add(AgentBlocker.SUSPENDED);
        }
        if (agency.readOnly()) {
            stops.add(AgentBlocker.READ_ONLY);
        }
        if (!entitlements.includedInPlan(agency.orgId(), key.feature())) {
            stops.add(AgentBlocker.PLAN);
        }
        return stops;
    }

    /**
     * Prérequis que l'agence lève elle-même. Le suivi des leads écrit par WhatsApp : il lui faut un
     * compte relié et un modèle approuvé par Meta. Un modèle approuvé de l'agence suffit tant que
     * le plan n'envoie rien (lot 5.1) ; l'envoi d'une étape exige le sien, dans la langue du client
     * (lot 5.2, EX-AGT-064).
     */
    private List<AgentBlocker> waits(AgentKey key, Agency agency) {
        if (key != AgentKey.FOLLOW_UP) {
            return List.of();
        }
        boolean linked =
                whatsapp.findByOrgId(agency.orgId())
                        .filter(c -> Boolean.TRUE.equals(c.isEnabled()))
                        .isPresent();
        if (!linked) {
            return List.of(AgentBlocker.WHATSAPP_NOT_LINKED);
        }
        boolean approved =
                templates.findByOrgIdOrderByTitleAscLanguageDesc(agency.orgId()).stream()
                        .anyMatch(t -> t.getStatus() == TemplateStatus.APPROVED);
        return approved ? List.of() : List.of(AgentBlocker.TEMPLATE_NOT_APPROVED);
    }

    private Status status(AgentKey key, Stored s, Agency agency) {
        List<AgentBlocker> stops = stops(key, agency);
        if (!stops.isEmpty()) {
            return new Status(AgentState.BLOCKED, stops);
        }
        List<AgentBlocker> waits = waits(key, agency);
        if (!s.enabled()) {
            // Éteint : la carte nomme déjà ce qu'il faudra lever avant qu'il travaille.
            return new Status(AgentState.OFF, waits);
        }
        if (!waits.isEmpty()) {
            return new Status(AgentState.WAITING, waits);
        }
        if (!s.ai()) {
            return new Status(AgentState.ON_NO_AI, List.of());
        }
        List<AgentBlocker> aiOnly = new ArrayList<>();
        // L'IA de l'estimation s'allumait avant le jeu d'essai, et chacun de ses textes est relu
        // par le garde-fou : là où elle est déjà demandée, seul un essai manqué la retient.
        boolean untested =
                key == AgentKey.VALUATION
                        ? trials.failed(agency.orgId(), key)
                        : !trials.passed(agency.orgId(), key);
        if (untested) aiOnly.add(AgentBlocker.AI_TEST);
        if (!agency.aiAvailable()) {
            aiOnly.add(AgentBlocker.AI_ANNEX);
        }
        if (agency.aiQuotaReached()) {
            aiOnly.add(AgentBlocker.AI_QUOTA);
        }
        if (key == AgentKey.VALUATION && agency.trial()) {
            // D-AGT-14, pour l'estimation seulement : l'essai donne le calcul, pas le modèle.
            aiOnly.add(AgentBlocker.AI_TRIAL);
        }
        return new Status(aiOnly.isEmpty() ? AgentState.ON : AgentState.ON_NO_AI, aiOnly);
    }

    private Card card(AgentKey key, Stored s, Agency agency) {
        Status status = status(key, s, agency);
        String planRequired =
                status.blockers().contains(AgentBlocker.PLAN)
                        ? PlanFeatures.minimum(key.feature()).map(p -> p.label()).orElse(null)
                        : null;
        return new Card(
                key,
                key.label(),
                status.state(),
                s.enabled(),
                s.ai(),
                status.blockers(),
                planRequired,
                figures(key, agency.orgId()),
                todo(key, status, agency.orgId()),
                s.changedAt(),
                s.changedByName(),
                AgentPreviewService.available(key),
                ownSettings(key, s));
    }

    /**
     * Chaque agent IA apporte ses compteurs avec son lot (alertes au lot 3, estimations au lot 4,
     * plans de suivi au lot 5). Un chiffre non compté est rendu null, jamais zéro.
     *
     * <p>Assistant du portail (lot 2) : fenêtres ouvertes sur le domaine de l'agence et visiteurs
     * qui lui ont été transmis, d'où qu'ils viennent, sur 7 jours. « Devenus visite » attend la
     * marque du dossier d'un visiteur transmis.
     *
     * <p>Diffusion des annonces (lot 3) : annonces contrôlées au moins une fois, alertes ouvertes
     * et alertes closes parce que leur cause a disparu, sur 7 jours.
     *
     * <p>Estimation du bien (lot 4) : estimations demandées, celles qui n'ont pas donné de chiffre
     * et avis de valeur produits en PDF, sur 7 jours.
     *
     * <p>Suivi des leads (lot 5.1) : plans proposés sur 7 jours. Les plans validés et les plans
     * arrêtés par une réponse se comptent avec la validation (5.2) et les arrêts (5.3).
     */
    private List<Figure> figures(AgentKey key, String orgId) {
        if (key == AgentKey.SYNDICATION) {
            ListingAlertFigures.Week week = listingAlerts.week(orgId);
            return List.of(
                    new Figure("LISTINGS_CHECKED", week.checked()),
                    new Figure("ALERTS_OPEN", week.opened()),
                    new Figure("ALERTS_FIXED", week.fixed()));
        }
        if (key == AgentKey.VALUATION) {
            ValuationFigures.Week week = valuations.week(orgId);
            return List.of(
                    new Figure("VALUATIONS", week.valuations()),
                    new Figure("VALUATIONS_WITHOUT_FIGURE", week.withoutFigure()),
                    new Figure("VALUATION_PDFS", week.pdfs()));
        }
        if (key == AgentKey.FOLLOW_UP) {
            return List.of(
                    new Figure("PLANS_PROPOSED", followUps.proposedThisWeek(orgId)),
                    new Figure("PLANS_VALIDATED", followUps.validated(orgId)),
                    new Figure("PLANS_STOPPED_BY_REPLY", followUps.replies(orgId)));
        }
        if (key != AgentKey.PORTAL) {
            return FIGURES.get(key).stream().map(code -> new Figure(code, null)).toList();
        }
        PortalAssistantDays.Week week = portalDays.week(orgId);
        return List.of(
                new Figure("CONVERSATIONS", week.conversations()),
                new Figure("HANDOFFS", week.handoffs()),
                new Figure("HANDOFF_VISITS", null));
    }

    /**
     * Ce qu'il reste à traiter, pour un agent IA qui travaille ; null = pas compté. Diffusion des
     * annonces : les alertes ouvertes de l'agence. Suivi des leads : les plans à valider.
     */
    private Integer todo(AgentKey key, Status status, String orgId) {
        if (!status.state().running()) {
            return null;
        }
        if (key == AgentKey.SYNDICATION) {
            return (int) Math.min(Integer.MAX_VALUE, listingAlerts.open(orgId));
        }
        if (key == AgentKey.FOLLOW_UP) {
            return (int) Math.min(Integer.MAX_VALUE, followUps.toValidate(orgId));
        }
        return null;
    }

    private Consumption consumption(String orgId, Agency agency) {
        MessageQuotaService.Status m = messageQuota.status(orgId);
        AgencyPlan.Effective plan = agencyPlan.fresh(orgId);
        return new Consumption(
                m.period(),
                plan.paid() ? plan.plan().label() : null,
                plan.seats(),
                new Meter(agency.aiUsage().used(), agency.aiUsage().limit()),
                new Meter(m.usedUnits(), m.includedUnits() + m.packUnits()),
                m.counted());
    }

    // ------------------------------------------------------------------ réglages

    private Map<AgentKey, Stored> stored(String orgId) {
        Map<AgentKey, Stored> result = new EnumMap<>(AgentKey.class);
        for (AgentKey k : AgentKey.values()) {
            result.put(k, Stored.NONE);
        }
        if (orgId == null || orgId.isBlank()) {
            return result;
        }
        // Projection, pas l'entité : une session longue ne rend pas un ancien réglage.
        List<Map<String, Object>> rows = settings.findSettingsMap(orgId);
        Map<String, Object> all = rows.isEmpty() ? null : rows.get(0);
        if (all == null || !(all.get(SECTION) instanceof Map<?, ?> section)) {
            return result;
        }
        for (AgentKey k : AgentKey.values()) {
            if (section.get(k.name()) instanceof Map<?, ?> a) {
                Map<String, Object> own = new LinkedHashMap<>();
                if (a.get("settings") instanceof Map<?, ?> m) {
                    m.forEach((name, value) -> own.put(String.valueOf(name), value));
                }
                result.put(
                        k,
                        new Stored(
                                Boolean.TRUE.equals(a.get("enabled")),
                                Boolean.TRUE.equals(a.get("ai")),
                                own,
                                text(a.get("changedAt")),
                                text(a.get("changedBy")),
                                text(a.get("changedByName"))));
            }
        }
        return result;
    }

    private void write(String orgId, AgentKey key, Stored s) {
        OrganizationSettings entity =
                settings.findByOrgId(orgId)
                        .orElseGet(
                                () -> {
                                    OrganizationSettings created = new OrganizationSettings();
                                    created.setOrgId(orgId);
                                    return created;
                                });
        Map<String, Object> all =
                entity.getSettings() == null
                        ? new HashMap<>()
                        : new HashMap<>(entity.getSettings());
        Map<String, Object> section = new HashMap<>();
        if (all.get(SECTION) instanceof Map<?, ?> old) {
            old.forEach((name, value) -> section.put(String.valueOf(name), value));
        }
        Map<String, Object> agent = new HashMap<>();
        agent.put("enabled", s.enabled());
        agent.put("ai", s.ai());
        agent.put("settings", s.settings());
        agent.put("changedAt", s.changedAt());
        agent.put("changedBy", s.changedBy());
        if (s.changedByName() != null) {
            agent.put("changedByName", s.changedByName());
        }
        section.put(key.name(), agent);
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.saveAndFlush(entity);
    }

    /** EX-AGT-010 : qui, quand, quel agent IA, quel changement. */
    private void log(
            String orgId,
            AgentKey key,
            AuditAction action,
            String field,
            Object value,
            String details) {
        AuditEventEntity event = new AuditEventEntity();
        event.setEntityType(AuditEntityType.ORGANIZATION);
        event.setEntityId(
                organizations.findByOrgId(orgId).map(OrganizationEntity::getId).orElse(0L));
        event.setAction(action);
        event.setUserId(CurrentUser.id().orElse(null));
        event.setOrgId(orgId);
        Map<String, Object> diff = new LinkedHashMap<>();
        diff.put("agent", key.name());
        diff.put("field", field);
        diff.put("value", value);
        diff.put("details", details);
        // Le nom au moment du changement : l'historique le dit encore si le compte disparaît.
        CurrentUser.displayName().ifPresent(name -> diff.put("by", name));
        event.setDiff(diff);
        LocalDateTime now = LocalDateTime.now();
        event.setCreatedAt(now);
        event.setUpdatedAt(now);
        audit.save(event);
    }

    private static String text(Object v) {
        return v == null ? null : v.toString();
    }
}
