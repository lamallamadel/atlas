package com.example.backend.followup;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.service.TemplateFieldResolver;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.example.backend.whatsapptemplates.TemplateText;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Plans de suivi (SF-33, UC-AGT4, lot 5.1) : la proposition, sa lecture dans « Relances et visites
 * » et dans le dossier, et le refus d'un membre. Aucun message n'est mis en file ici : la
 * validation et l'envoi arrivent avec le lot 5.2.
 *
 * <p>Les textes viennent des modèles de l'agence, ou de la bibliothèque d'Atlas quand elle ne les a
 * pas encore repris (EX-AGT-075) : proposer un plan n'appelle aucun modèle d'IA.
 */
@Service
public class FollowUpPlans {

    /** R-AGT-11 : J+1, J+3, J+7 et J+14, quatre messages au plus sans réponse. */
    static final List<Integer> DEFAULT_DELAYS = List.of(1, 3, 7, 14);

    static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    public static final String WHATSAPP = "WHATSAPP";
    public static final String EMAIL = "EMAIL";

    private static final int MAX_LIST = 200;
    private static final Set<String> STATUSES =
            Set.of(
                    FollowUpPlan.PROPOSED,
                    FollowUpPlan.ACTIVE,
                    FollowUpPlan.PAUSED,
                    FollowUpPlan.STOPPED,
                    FollowUpPlan.DONE,
                    FollowUpPlan.DISMISSED);

    /**
     * @param dueOn jour prévu : celui de l'échéance une fois le plan validé ; avant, le jour où
     *     l'étape partirait si le plan était validé aujourd'hui
     */
    public record StepView(
            int position,
            int delayDays,
            LocalDate dueOn,
            String channel,
            String category,
            String templateName,
            String text,
            boolean queued,
            int postponements,
            String status) {}

    public record View(
            Long id,
            Long dossierId,
            String clientName,
            String agentName,
            String status,
            String language,
            LocalDateTime silentSince,
            LocalDateTime createdAt,
            String stopReason,
            String stoppedByName,
            LocalDateTime stoppedAt,
            boolean canManage,
            boolean canValidate,
            boolean canEdit,
            List<StepView> steps) {}

    /**
     * @param enabled l'agent IA « Suivi des leads » travaille pour l'agence
     * @param plan dernier plan du dossier ; null s'il n'en a jamais eu
     */
    public record Overview(boolean enabled, View plan) {}

    public record Inbox(boolean enabled, List<View> plans) {}

    private record Draft(int delay, String channel, String category, String template) {}

    @Autowired private com.example.backend.visits.VisitSettingsService visits;
    private final FollowUpPlanRepository plans;
    private final FollowUpStepRepository steps;
    private final DossierRepository dossiers;
    private final ConsentementRepository consents;
    private final WhatsAppTemplateRepository templates;
    private final TemplateFieldResolver fields;
    private final AgentsService agents;
    private final EntityManager em;

    @Autowired @org.springframework.context.annotation.Lazy
    private com.example.backend.service.OutboundMessageService outbound;

    @Autowired private com.example.backend.messagequota.MessageQuotaService quota;
    @Autowired private com.example.backend.whatsapptemplates.AutomaticTemplates automatic;
    @Autowired private com.example.backend.billing.SubscriptionService subscriptions;
    @Autowired private com.example.backend.platform.SuspendedOrganizations suspended;

    public FollowUpPlans(
            FollowUpPlanRepository plans,
            FollowUpStepRepository steps,
            DossierRepository dossiers,
            ConsentementRepository consents,
            WhatsAppTemplateRepository templates,
            TemplateFieldResolver fields,
            AgentsService agents,
            EntityManager em) {
        this.plans = plans;
        this.steps = steps;
        this.dossiers = dossiers;
        this.consents = consents;
        this.templates = templates;
        this.fields = fields;
        this.agents = agents;
        this.em = em;
    }

    // ------------------------------------------------------------------ lecture

    /**
     * Plans de l'agence dans cet état, le client le plus longtemps silencieux d'abord.
     *
     * @param mine seulement les dossiers suivis par l'utilisateur (« Mes clients »)
     */
    @Transactional(readOnly = true)
    public Inbox list(String status, boolean mine) {
        String wanted =
                status == null || status.isBlank()
                        ? FollowUpPlan.PROPOSED
                        : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(wanted)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "PLAN_STATUS_UNKNOWN: Cet état de plan n'existe pas.");
        }
        String org = TenantContext.getOrgId();
        List<FollowUpPlan> found =
                plans.findByOrgIdAndStatusOrderBySilentSinceAscIdAsc(
                        org, wanted, PageRequest.of(0, MAX_LIST));
        String me = CurrentUser.id().orElse(null);
        Map<Long, Dossier> clients =
                dossiers
                        .findAllById(found.stream().map(FollowUpPlan::getDossierId).toList())
                        .stream()
                        .filter(d -> org.equals(d.getOrgId()))
                        .filter(d -> !mine || (me != null && me.equals(d.getAssignedTo())))
                        .collect(Collectors.toMap(Dossier::getId, Function.identity()));
        Map<Long, List<FollowUpStep>> byPlan = stepsOf(found);
        var hours = visits.get(org);
        boolean approval = Boolean.TRUE.equals(agents.followSettings(org).get("managerApproval"));
        return new Inbox(
                agents.running(org, AgentKey.FOLLOW_UP),
                found.stream()
                        .filter(p -> clients.containsKey(p.getDossierId()))
                        .map(p -> view(p, clients.get(p.getDossierId()), byPlan, hours, approval))
                        .toList());
    }

    /** Dernier plan du dossier, ouvert ou non : un ancien plan reste lisible (CA-AGT-062). */
    @Transactional(readOnly = true)
    public Overview of(Long dossierId) {
        Dossier d = require(dossierId);
        View plan =
                plans.findFirstByOrgIdAndDossierIdOrderByIdDesc(d.getOrgId(), dossierId)
                        .map(p -> view(p, d, stepsOf(List.of(p))))
                        .orElse(null);
        return new Overview(agents.running(d.getOrgId(), AgentKey.FOLLOW_UP), plan);
    }

    // ------------------------------------------------------------------ décision d'un membre

    /** Un membre écarte le plan proposé : rien n'est parti, rien ne partira. */
    @Transactional
    public void dismiss(Long id) {
        FollowUpPlan p =
                plans.findByOrgIdAndId(TenantContext.getOrgId(), id)
                        .filter(x -> x.getOrgId().equals(TenantContext.getOrgId()))
                        .orElseThrow(
                                () -> new EntityNotFoundException("Plan de suivi introuvable"));
        require(p.getDossierId());
        if (!FollowUpPlan.PROPOSED.equals(p.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "PLAN_NOT_PROPOSED: Ce plan de suivi n'attend plus de décision.");
        }
        p.close(
                FollowUpPlan.DISMISSED,
                FollowUpPlan.BY_MEMBER,
                CurrentUser.id().orElse("unknown"),
                CurrentUser.displayName().orElse(null),
                LocalDateTime.now());
        plans.save(p);
    }

    // ------------------------------------------------------------------ proposition

    /**
     * Propose un plan pour un client silencieux ; rend faux quand rien n'est proposé. À appeler
     * dans l'agence du dossier, par la tâche de fond : ni message ni appel à un modèle.
     *
     * <p>Rien n'est proposé si le dossier a déjà un plan ouvert, si l'agence n'a pas écrit au
     * client depuis la fin du plan précédent (un plan écarté ne revient pas de lui-même), ou si le
     * client n'a donné aucun accord « suivi de la demande » sur un canal joignable (R-AGT-15).
     */
    @Transactional
    public boolean propose(Dossier d, LocalDateTime now) {
        String org = d.getOrgId();
        FollowUpPlan last =
                plans.findFirstByOrgIdAndDossierIdOrderByIdDesc(org, d.getId()).orElse(null);
        if (last != null) {
            if (FollowUpPlan.OPEN.contains(last.getStatus())) {
                return false;
            }
            LocalDateTime ended =
                    last.getStoppedAt() != null ? last.getStoppedAt() : last.getUpdatedAt();
            LocalDateTime written = lastWritten(d);
            if (written == null || !written.isAfter(ended)) {
                return false;
            }
        }
        var config = agents.followSettings(org);
        List<?> channels =
                config.get("channels") instanceof List<?> selected
                        ? selected
                        : List.of(WHATSAPP, "SMS", EMAIL);
        List<?> delays = config.get("delays") instanceof List<?> custom ? custom : DEFAULT_DELAYS;
        List<Draft> drafts = new ArrayList<>();
        for (int i = 0; i < delays.size(); i++) {
            boolean other = i == 2 && delays.size() == 4;
            boolean finalStep = i > 0 && i == delays.size() - 1;
            String category = other ? FollowUpStep.OTHER_LISTINGS : FollowUpStep.FOLLOW_UP;
            String channel =
                    channels.stream()
                            .map(Object::toString)
                            .filter(c -> permitted(d, c, category))
                            .findFirst()
                            .orElse(null);
            if (channel == null) continue;
            if (finalStep && !config.containsKey("channels") && permitted(d, EMAIL, category))
                channel = EMAIL;
            String template =
                    i == 0
                            ? WhatsAppTemplateCatalog.PLAN_FIRST
                            : finalStep
                                    ? WhatsAppTemplateCatalog.PLAN_LAST
                                    : other
                                            ? WhatsAppTemplateCatalog.PLAN_OTHER_LISTINGS
                                            : WhatsAppTemplateCatalog.PLAN_SECOND;
            drafts.add(new Draft(((Number) delays.get(i)).intValue(), channel, category, template));
        }
        if (drafts.isEmpty()) return false;
        String language = language(d);
        FollowUpPlan plan = new FollowUpPlan();
        plan.setOrgId(org);
        plan.setDossierId(d.getId());
        plan.setLanguage(language);
        plan.setSilentSince(lastSign(d));
        plan.setOpenKey(FollowUpPlan.openKey(org, d.getId()));
        plan.setCreatedAt(now);
        plan.setUpdatedAt(now);
        plan = plans.save(plan);
        notifyMember(d, "Plan de suivi à valider");
        int position = 0;
        for (Draft draft : drafts) {
            FollowUpStep s = new FollowUpStep();
            s.setOrgId(org);
            s.setPlanId(plan.getId());
            s.setPosition(++position);
            s.setDelayDays(draft.delay());
            s.setChannel(draft.channel());
            s.setCategory(draft.category());
            s.setTemplateName(draft.template());
            s.setText(text(d, draft.template(), language));
            s.setCreatedAt(now);
            s.setUpdatedAt(now);
            steps.save(s);
        }
        return true;
    }

    /**
     * Dossier clos : un plan proposé est écarté, un plan en cours est arrêté, avec la cause
     * (R-AGT-14).
     */
    @Transactional
    public void closeFor(String org, Long dossierId) {
        halt(org, dossierId, FollowUpPlan.CASE_CLOSED);
    }

    // ------------------------------------------------------------------ règles

    /** Texte de l'agence si elle a repris ce modèle, sinon celui de la bibliothèque d'Atlas. */
    private String text(Dossier d, String template, String language) {
        TemplateText library =
                WhatsAppTemplateCatalog.find(template, language)
                        .map(e -> TemplateText.parse(e.source()))
                        .orElseThrow(
                                () ->
                                        new IllegalStateException(
                                                "Modèle de suivi absent : " + template));
        TemplateText own =
                templates
                        .findByOrgIdAndNameAndLanguage(d.getOrgId(), template, language)
                        .map(TemplateText::of)
                        .filter(TemplateText::fillable)
                        .orElse(library);
        String filled = fill(d, own, language);
        return filled != null ? filled : fill(d, library, language);
    }

    private String fill(Dossier d, TemplateText text, String language) {
        TemplateFieldResolver.Resolved r = fields.resolve(d, text.fields(), language, null, false);
        return r.missing() == null ? text.fill(r.values()) : null;
    }

    private boolean granted(Dossier d, ConsentementChannel channel, ConsentementType type) {
        List<ConsentementEntity> found =
                consents.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        d.getId(), channel, type);
        if (found.isEmpty()) {
            return false;
        }
        ConsentementEntity latest = found.get(0);
        return latest.getStatus() == ConsentementStatus.GRANTED
                && (latest.getExpiresAt() == null
                        || latest.getExpiresAt().isAfter(LocalDateTime.now()));
    }

    private static boolean filled(String value) {
        return value != null && !value.isBlank();
    }

    private static String language(Dossier d) {
        String locale = d.getLocale();
        return locale != null && locale.toLowerCase(Locale.ROOT).startsWith("ar") ? "ar" : "fr";
    }

    /** Dernier signe de vie du dossier : la même mesure que « Relances ». */
    private LocalDateTime lastSign(Dossier d) {
        LocalDateTime last =
                em.createQuery(
                                "SELECT MAX(a.createdAt) FROM ActivityEntity a WHERE a.dossier = :d",
                                LocalDateTime.class)
                        .setParameter("d", d)
                        .getSingleResult();
        return last == null ? d.getCreatedAt() : last;
    }

    /** Dernier message de l'agence au client ; null si elle ne lui a jamais écrit. */
    private LocalDateTime lastWritten(Dossier d) {
        return em.createQuery(
                        "SELECT MAX(m.timestamp) FROM MessageEntity m WHERE m.dossier = :d AND"
                                + " m.direction = :out",
                        LocalDateTime.class)
                .setParameter("d", d)
                .setParameter("out", MessageDirection.OUTBOUND)
                .getSingleResult();
    }

    private Map<Long, List<FollowUpStep>> stepsOf(List<FollowUpPlan> found) {
        if (found.isEmpty()) {
            return Map.of();
        }
        return steps
                .findByPlanIdInOrderByPlanIdAscPositionAsc(
                        found.stream().map(FollowUpPlan::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(FollowUpStep::getPlanId));
    }

    private View view(FollowUpPlan p, Dossier d, Map<Long, List<FollowUpStep>> byPlan) {
        return view(
                p,
                d,
                byPlan,
                visits.get(p.getOrgId()),
                Boolean.TRUE.equals(agents.followSettings(p.getOrgId()).get("managerApproval")));
    }

    private View view(
            FollowUpPlan p,
            Dossier d,
            Map<Long, List<FollowUpStep>> byPlan,
            com.example.backend.visits.VisitSettingsService.VisitSettings hours,
            boolean needsApproval) {
        LocalDate today = LocalDate.now(MOROCCO);
        Function<FollowUpStep, LocalDate> dueOn =
                s ->
                        s.getDueAt() != null
                                ? s.getDueAt().toLocalDate()
                                : FollowUpPlan.PROPOSED.equals(p.getStatus())
                                        ? FollowSchedule.opening(
                                                        today.plusDays(s.getDelayDays())
                                                                .atStartOfDay(),
                                                        hours)
                                                .toLocalDate()
                                        : null;
        boolean manager = AccessPolicy.isManagerOrAdmin() && !CurrentUser.hasAnyRole("SUPER_ADMIN");
        boolean manage =
                manager || CurrentUser.id().filter(u -> u.equals(d.getAssignedTo())).isPresent();
        boolean approve = manager || (manage && !needsApproval);
        return new View(
                p.getId(),
                p.getDossierId(),
                d.getLeadName() == null ? "" : d.getLeadName(),
                d.getAssignedToName(),
                p.getStatus(),
                p.getLanguage(),
                p.getSilentSince(),
                p.getCreatedAt(),
                p.getStopReason(),
                p.getStoppedByName(),
                p.getStoppedAt(),
                manage,
                approve,
                approve || (manage && p.getValidatedAt() == null),
                byPlan.getOrDefault(p.getId(), List.of()).stream()
                        .map(
                                s ->
                                        new StepView(
                                                s.getPosition(),
                                                s.getDelayDays(),
                                                dueOn.apply(s),
                                                s.getChannel(),
                                                s.getCategory(),
                                                s.getTemplateName(),
                                                s.getText(),
                                                s.getOutboundMessageId() != null
                                                        && "PLANNED".equals(s.getStatus()),
                                                s.getPostponed(),
                                                s.getStatus()))
                        .toList());
    }

    private static ResponseStatusException conflict(String code) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT, code + ": vérifiez le plan de suivi.");
    }

    private boolean permitted(Dossier d, String channel, String category) {
        var c = ConsentementChannel.valueOf(channel);
        return filled(EMAIL.equals(channel) ? d.getLeadEmail() : d.getLeadPhone())
                && granted(d, c, ConsentementType.TRANSACTIONNEL)
                && (!FollowUpStep.OTHER_LISTINGS.equals(category)
                        || granted(d, c, ConsentementType.MARKETING));
    }

    private List<FollowUpStep> sequence(FollowUpPlan p) {
        return steps.findByPlanIdInOrderByPlanIdAscPositionAsc(List.of(p.getId()));
    }

    @Autowired @org.springframework.context.annotation.Lazy
    private com.example.backend.service.NotificationService notifications;

    @Autowired private com.example.backend.service.WhatsAppSessionWindowService sessions;

    @Autowired @org.springframework.context.annotation.Lazy
    private com.example.backend.ai.AiProposals proposals;

    @Autowired private com.example.backend.brain.BrainClientService brain;

    private void notifyMember(Dossier d, String title) {
        notifications.createInAppNotification(
                d.getOrgId(),
                d.getId(),
                com.example.backend.service.NotificationService.recipientFor(d),
                title,
                "Consultez le plan dans l’onglet IA du dossier.",
                "/pro/dossiers/" + d.getId() + "?onglet=ia");
    }

    @org.springframework.context.event.EventListener
    @Transactional
    public void appointment(com.example.backend.event.AppointmentCreatedEvent event) {
        var a = event.getAppointment();
        if (a.getDossier() != null && AppointmentStatus.PLANNED.contains(a.getStatus()))
            halt(a.getOrgId(), a.getDossier().getId(), "VISIT");
    }

    @Transactional
    public void received(String org, Long id) {
        var open = plans.findByOrgIdAndDossierIdAndStatusIn(org, id, FollowUpPlan.OPEN);
        if (open.isEmpty()) return;
        var p = open.get(0);
        boolean active = p.getValidatedAt() != null;
        halt(org, id, "REPLY");
        if (!active || !agents.aiAllowed(org, AgentKey.FOLLOW_UP)) return;
        var d = dossiers.findById(id).filter(x -> org.equals(x.getOrgId())).orElse(null);
        if (d == null || !permitted(d, WHATSAPP, FollowUpStep.FOLLOW_UP)) return;
        brain.agentText(
                        com.example.backend.ai.AiFunction.FOLLOW_UP,
                        Map.of(
                                "task",
                                "reply",
                                "language",
                                p.getLanguage(),
                                "facts",
                                Map.of("event", "message_received")))
                .filter(
                        text ->
                                text.length() <= 500
                                        && !text.matches("(?is).*(https?:|www[.]|@|[<>]|[0-9]).*"))
                .ifPresent(
                        text ->
                                proposals.propose(
                                        org,
                                        id,
                                        com.example.backend.ai.AiProposal.FOLLOW_UP,
                                        "Réponse proposée après le message du client",
                                        Map.of(
                                                "message",
                                                text,
                                                "language",
                                                p.getLanguage(),
                                                "channel",
                                                WHATSAPP,
                                                "engine",
                                                "AI"),
                                        d.getAnnonceId()));
    }

    public boolean duringHours(String org) {
        var now = LocalDateTime.now(MOROCCO);
        return FollowSchedule.opening(now, visits.get(org)).equals(now);
    }

    public boolean sendable(com.example.backend.entity.OutboundMessageEntity message) {
        String org = message.getOrgId();
        if (!subscriptions.access(org).canWrite() || !agents.running(org, AgentKey.FOLLOW_UP))
            return false;
        var d =
                dossiers.findById(message.getDossierId())
                        .filter(x -> org.equals(x.getOrgId()))
                        .orElse(null);
        if (d == null
                || d.getArchivedAt() != null
                || Set.of("WON", "LOST").contains(d.getStatus().name())) return false;
        var p = plans.findFirstByOrgIdAndDossierIdOrderByIdDesc(org, d.getId()).orElse(null);
        if (p == null || !"ACTIVE".equals(p.getStatus())) return false;
        return sequence(p).stream()
                .anyMatch(
                        s ->
                                message.getId().equals(s.getOutboundMessageId())
                                        && permitted(d, s.getChannel(), s.getCategory())
                                        && message.getTo()
                                                .equals(
                                                        EMAIL.equals(s.getChannel())
                                                                ? d.getLeadEmail()
                                                                : d.getLeadPhone()));
    }

    private void end(FollowUpPlan p, String reason) {
        if ("STOP".equals(reason))
            dossiers.findById(p.getDossierId())
                    .filter(d -> p.getOrgId().equals(d.getOrgId()))
                    .ifPresent(d -> notifyMember(d, "Plan arrêté à la demande du client"));
        p.close(
                FollowUpPlan.PROPOSED.equals(p.getStatus())
                        ? FollowUpPlan.DISMISSED
                        : FollowUpPlan.STOPPED,
                reason,
                CurrentUser.id().orElse(null),
                CurrentUser.displayName().orElse(null),
                LocalDateTime.now());
        for (var s : sequence(p))
            if (s.getOutboundMessageId() != null) {
                var msg =
                        em.find(
                                com.example.backend.entity.OutboundMessageEntity.class,
                                s.getOutboundMessageId(),
                                jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                if (msg != null
                        && p.getOrgId().equals(msg.getOrgId())
                        && Set.of("QUEUED", "THROTTLED").contains(msg.getStatus().name()))
                    msg.setStatus(com.example.backend.entity.enums.OutboundMessageStatus.CANCELLED);
            }
    }

    @Transactional
    public View decide(Long id, int position, String body, String action) {
        if (CurrentUser.hasAnyRole("SUPER_ADMIN"))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SUPPORT_READ_ONLY");
        String org = TenantContext.getOrgId();
        var p = plans.findByOrgIdAndId(org, id).orElseThrow(EntityNotFoundException::new);
        Dossier d = require(p.getDossierId());
        boolean manager = AccessPolicy.isManagerOrAdmin();
        if (!manager && !CurrentUser.id().filter(u -> u.equals(d.getAssignedTo())).isPresent())
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "PLAN_ASSIGNEE: dossier non attribué à cet agent.");
        if (!agents.running(org, AgentKey.FOLLOW_UP)) throw conflict("AGENT_OFF");
        var seq = sequence(p);
        LocalDateTime now = LocalDateTime.now(MOROCCO);
        if ("STOP".equals(action)) {
            if (!Set.of("ACTIVE", "PAUSED").contains(p.getStatus()))
                throw conflict("PLAN_NOT_ACTIVE");
            end(p, "MEMBER");
        } else if ("EDIT".equals(action)) {
            if (!FollowUpPlan.OPEN.contains(p.getStatus())) throw conflict("STEP_ALREADY_SENT");
            var s =
                    seq.stream()
                            .filter(x -> x.getPosition() == position)
                            .findFirst()
                            .orElseThrow(EntityNotFoundException::new);
            if (s.getOutboundMessageId() != null || !"PLANNED".equals(s.getStatus()))
                throw conflict("STEP_ALREADY_SENT");
            if (body == null || body.isBlank() || body.length() > 1024)
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "STEP_TEXT: 1 à 1024 caractères.");
            if (p.getValidatedAt() != null
                    && !manager
                    && Boolean.TRUE.equals(agents.followSettings(org).get("managerApproval")))
                throw conflict("MANAGER_REQUIRED");
            s.setText(body.strip());
        } else {
            if (!"PROPOSED".equals(p.getStatus())) throw conflict("PLAN_NOT_PROPOSED");
            if (!manager && Boolean.TRUE.equals(agents.followSettings(org).get("managerApproval")))
                throw conflict("MANAGER_REQUIRED");
            var hours = visits.get(org);
            for (var s : seq) {
                if (!permitted(d, s.getChannel(), s.getCategory()))
                    throw conflict("CONSENT_MISSING");
                s.schedule(
                        FollowSchedule.opening(
                                now.toLocalDate().plusDays(s.getDelayDays()).atStartOfDay(),
                                hours));
            }
            if (!quota.allows(org, 1)) throw conflict("MESSAGE_QUOTA");
            p.activate(CurrentUser.id().orElseThrow(), LocalDateTime.now());
        }
        return view(p, d, Map.of(id, seq));
    }

    @Transactional
    public void halt(String org, Long dossierId, String reason) {
        for (var row : plans.findByOrgIdAndDossierIdAndStatusIn(org, dossierId, FollowUpPlan.OPEN))
            plans.findByOrgIdAndId(org, row.getId())
                    .filter(p -> FollowUpPlan.OPEN.contains(p.getStatus()))
                    .ifPresent(p -> end(p, reason));
    }

    @Transactional
    public void unsubscribe(String org, String phone) {
        var numbers = com.example.backend.people.PhoneNumbers.variants(phone);
        if (numbers.isEmpty()) return;
        for (Dossier d :
                em.createQuery(
                                "select d from Dossier d where d.orgId=:org and d.leadPhone in :phones",
                                Dossier.class)
                        .setParameter("org", org)
                        .setParameter("phones", numbers)
                        .getResultList()) {
            halt(org, d.getId(), "STOP");
            for (var type : List.of(ConsentementType.TRANSACTIONNEL, ConsentementType.MARKETING)) {
                if (!granted(d, ConsentementChannel.WHATSAPP, type)) continue;
                var proof = new ConsentementEntity();
                proof.setOrgId(org);
                proof.setDossier(d);
                proof.setChannel(ConsentementChannel.WHATSAPP);
                proof.setConsentType(type);
                proof.setStatus(ConsentementStatus.REVOKED);
                proof.setMeta(Map.of("source", "WHATSAPP_STOP"));
                consents.save(proof);
            }
        }
    }

    @Transactional
    public void dispatch(String org, Long id, LocalDateTime now) {
        var p = plans.findByOrgIdAndId(org, id).orElse(null);
        if (p == null || !Set.of("ACTIVE", "PAUSED").contains(p.getStatus())) return;
        if (suspended.isSuspended(org) || !subscriptions.access(org).canWrite()) {
            end(p, "AGENCY_BLOCKED");
            return;
        }
        if (!agents.running(org, AgentKey.FOLLOW_UP)) {
            end(p, "AGENT_OFF");
            return;
        }
        var d =
                dossiers.findById(p.getDossierId())
                        .filter(x -> org.equals(x.getOrgId()))
                        .orElse(null);
        if (d == null
                || d.getArchivedAt() != null
                || Set.of("WON", "LOST").contains(d.getStatus().name())) {
            end(p, "CASE_CLOSED");
            return;
        }
        if (em.createQuery(
                                "select count(a) from AppointmentEntity a where a.dossier=:d and a.status in :states and a.startTime>:now",
                                Long.class)
                        .setParameter("d", d)
                        .setParameter("states", AppointmentStatus.PLANNED)
                        .setParameter("now", LocalDateTime.now())
                        .getSingleResult()
                > 0) {
            end(p, "VISIT");
            return;
        }
        if (em.createQuery(
                                "select count(m) from MessageEntity m where m.dossier=:d and m.direction=:dir and m.createdAt>=:since",
                                Long.class)
                        .setParameter("d", d)
                        .setParameter("dir", MessageDirection.INBOUND)
                        .setParameter("since", p.getValidatedAt())
                        .getSingleResult()
                > 0) {
            end(p, "REPLY");
            return;
        }
        for (var s : sequence(p)) {
            if (!Set.of("PLANNED", "POSTPONED").contains(s.getStatus())) continue;
            if (s.getOutboundMessageId() != null) {
                var m =
                        em.find(
                                com.example.backend.entity.OutboundMessageEntity.class,
                                s.getOutboundMessageId());
                if (m == null || !org.equals(m.getOrgId())) return;
                switch (m.getStatus()) {
                    case SENT -> {
                        if (WHATSAPP.equals(s.getChannel())
                                && m.getSentAt() != null
                                && m.getSentAt().isAfter(LocalDateTime.now().minusHours(24)))
                            return;
                        s.finish("SENT");
                    }
                    case DELIVERED -> s.finish("SENT");
                    case FAILED, CANCELLED -> {
                        if ("131049".equals(m.getErrorCode())) {
                            s.delay(FollowSchedule.opening(now.plusHours(24), visits.get(org)));
                            notifyMember(
                                    d,
                                    s.getPostponed() == 2 && "SKIPPED".equals(s.getStatus())
                                            ? "Étape sautée après deux reports WhatsApp"
                                            : "Étape reportée par WhatsApp");
                        } else s.finish("FAILED");
                        return;
                    }
                    default -> {
                        return;
                    }
                }
                continue;
            }
            if (s.getDueAt() == null
                    || s.getDueAt().isAfter(now)
                    || !FollowSchedule.opening(now, visits.get(org)).equals(now)) return;
            if (!permitted(d, s.getChannel(), s.getCategory())) {
                end(p, "CONSENT_WITHDRAWN");
                return;
            }
            String channel = s.getChannel();
            Map<String, Object> payload = null;
            String template = null;
            if (WHATSAPP.equals(channel)) {
                var t =
                        templates
                                .findByOrgIdAndNameAndLanguage(
                                        org, s.getTemplateName(), p.getLanguage())
                                .map(TemplateText::of)
                                .filter(TemplateText::fillable)
                                .orElse(null);
                if (t != null) {
                    var values = fields.resolve(d, t.fields(), p.getLanguage(), null, false);
                    if (values.missing() == null && s.getText().equals(t.fill(values.values())))
                        payload =
                                automatic
                                        .payload(
                                                org,
                                                s.getTemplateName(),
                                                p.getLanguage(),
                                                values.values())
                                        .orElse(null);
                }
                if (payload != null) template = s.getTemplateName();
                else if (sessions.isWithinSessionWindow(org, d.getLeadPhone()))
                    payload = Map.of("body", s.getText());
                else {
                    var choices =
                            agents.followSettings(org).get("channels") instanceof List<?> c
                                    ? c
                                    : List.of(WHATSAPP, "SMS", EMAIL);
                    channel =
                            choices.stream()
                                    .skip(choices.indexOf(WHATSAPP) + 1L)
                                    .map(Object::toString)
                                    .filter(c -> permitted(d, c, s.getCategory()))
                                    .findFirst()
                                    .orElse(null);
                    if (channel == null) {
                        s.finish("SKIPPED");
                        return;
                    }
                }
            }
            if (!quota.allows(org, "SMS".equals(channel) ? 10 : 1)) {
                p.pause("MESSAGE_QUOTA");
                return;
            }
            if (payload == null)
                payload = Map.of("body", s.getText(), "htmlBody", orgHtml(s.getText()));
            p.resume();
            s.setChannel(channel);
            String to = EMAIL.equals(channel) ? d.getLeadEmail() : d.getLeadPhone();
            var msg =
                    outbound.createOutboundMessage(
                            d.getId(),
                            MessageChannel.valueOf(channel),
                            to,
                            template,
                            "Suivi de votre demande",
                            payload,
                            "plan:" + id + ":" + s.getPosition() + ":" + s.getPostponed(),
                            FollowUpStep.OTHER_LISTINGS.equals(s.getCategory())
                                    ? ConsentementType.MARKETING
                                    : ConsentementType.TRANSACTIONNEL);
            s.queued(msg.getId());
            return;
        }
        p.close("DONE", null, null, null, LocalDateTime.now());
    }

    private static String orgHtml(String body) {
        return org.springframework.web.util.HtmlUtils.htmlEscape(body);
    }

    private Dossier require(Long id) {
        return dossiers.findById(id)
                .filter(d -> d.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Dossier not found with id: " + id));
    }
}
