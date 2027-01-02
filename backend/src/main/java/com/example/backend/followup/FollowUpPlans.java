package com.example.backend.followup;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.WhatsAppTemplateRepository;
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
            List<StepView> steps) {}

    /**
     * @param enabled l'agent IA « Suivi des leads » travaille pour l'agence
     * @param plan dernier plan du dossier ; null s'il n'en a jamais eu
     */
    public record Overview(boolean enabled, View plan) {}

    public record Inbox(boolean enabled, List<View> plans) {}

    private record Draft(int delay, String channel, String category, String template) {}

    private final FollowUpPlanRepository plans;
    private final FollowUpStepRepository steps;
    private final DossierRepository dossiers;
    private final ConsentementRepository consents;
    private final WhatsAppTemplateRepository templates;
    private final TemplateFieldResolver fields;
    private final AgentsService agents;
    private final EntityManager em;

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
        return new Inbox(
                agents.running(org, AgentKey.FOLLOW_UP),
                found.stream()
                        .filter(p -> clients.containsKey(p.getDossierId()))
                        .map(p -> view(p, clients.get(p.getDossierId()), byPlan))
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
                plans.findById(id)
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
        boolean whatsapp =
                filled(d.getLeadPhone())
                        && granted(
                                d, ConsentementChannel.WHATSAPP, ConsentementType.TRANSACTIONNEL);
        boolean email =
                filled(d.getLeadEmail())
                        && granted(d, ConsentementChannel.EMAIL, ConsentementType.TRANSACTIONNEL);
        if (!whatsapp && !email) {
            return false;
        }
        String main = whatsapp ? WHATSAPP : EMAIL;
        // EX-AGT-069 : sans accord de prospection sur le canal, l'étape n'est pas proposée.
        boolean prospecting =
                granted(
                        d,
                        whatsapp ? ConsentementChannel.WHATSAPP : ConsentementChannel.EMAIL,
                        ConsentementType.MARKETING);
        List<Draft> drafts = new ArrayList<>();
        drafts.add(
                new Draft(
                        DEFAULT_DELAYS.get(0),
                        main,
                        FollowUpStep.FOLLOW_UP,
                        WhatsAppTemplateCatalog.PLAN_FIRST));
        drafts.add(
                new Draft(
                        DEFAULT_DELAYS.get(1),
                        main,
                        FollowUpStep.FOLLOW_UP,
                        WhatsAppTemplateCatalog.PLAN_SECOND));
        if (prospecting) {
            drafts.add(
                    new Draft(
                            DEFAULT_DELAYS.get(2),
                            main,
                            FollowUpStep.OTHER_LISTINGS,
                            WhatsAppTemplateCatalog.PLAN_OTHER_LISTINGS));
        }
        // Le dernier message passe par l'e-mail quand le client le permet : il ferme le suivi.
        drafts.add(
                new Draft(
                        DEFAULT_DELAYS.get(3),
                        email ? EMAIL : main,
                        FollowUpStep.FOLLOW_UP,
                        WhatsAppTemplateCatalog.PLAN_LAST));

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
        LocalDateTime now = LocalDateTime.now();
        for (FollowUpPlan p :
                plans.findByOrgIdAndDossierIdAndStatusIn(org, dossierId, FollowUpPlan.OPEN)) {
            p.close(
                    FollowUpPlan.PROPOSED.equals(p.getStatus())
                            ? FollowUpPlan.DISMISSED
                            : FollowUpPlan.STOPPED,
                    FollowUpPlan.CASE_CLOSED,
                    null,
                    null,
                    now);
            plans.save(p);
        }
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
        LocalDate today = LocalDate.now(MOROCCO);
        Function<FollowUpStep, LocalDate> dueOn =
                s ->
                        s.getDueAt() != null
                                ? s.getDueAt().toLocalDate()
                                : FollowUpPlan.PROPOSED.equals(p.getStatus())
                                        ? today.plusDays(s.getDelayDays())
                                        : null;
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
                                                s.getStatus()))
                        .toList());
    }

    private Dossier require(Long id) {
        return dossiers.findById(id)
                .filter(d -> d.getOrgId().equals(TenantContext.getOrgId()))
                .orElseThrow(() -> new EntityNotFoundException("Dossier not found with id: " + id));
    }
}
