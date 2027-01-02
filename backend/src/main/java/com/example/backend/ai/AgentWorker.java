package com.example.backend.ai;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.daylist.DayListService;
import com.example.backend.dto.CriteriaSuggestionResponse;
import com.example.backend.dto.PitchDraftResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.event.RecordChangedEvent;
import com.example.backend.followup.FollowUpPlans;
import com.example.backend.platform.SuspendedOrganizations;
import com.example.backend.publicapi.ApiEvent;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.DossierMatchingService;
import com.example.backend.service.PropertyPitchService;
import com.example.backend.util.TenantContext;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Prépare en arrière-plan ce que l'agent trouvera dans l'onglet « IA » du dossier (SF-27, lot 3) :
 * les critères d'un nouveau message, et un brouillon quand un client ne donne plus de nouvelles.
 * Rien n'est envoyé au client ni écrit sur le dossier. Agence coupée, suspendue ou en lecture
 * seule, dossier clos ou archivé : le travail est abandonné, vérifié juste avant l'appel au modèle.
 *
 * <p>Quand l'agent IA « Suivi des leads » travaille pour l'agence, un client silencieux reçoit un
 * plan de suivi à valider à la place du brouillon de relance (SF-33, EX-AGT-072) ; éteint, le
 * brouillon revient.
 */
@Component
public class AgentWorker {

    /** Les messages rapprochés d'un client sont lus ensemble. */
    static final int GROUP_MINUTES = 10;

    private static final Logger log = LoggerFactory.getLogger(AgentWorker.class);
    private static final int SILENT_MAX = 200;

    private final AgentQueue queue;
    private final AiProposals proposals;
    private final AiProposalRepository rows;
    private final AiSettings settings;
    private final EntitlementService features;
    private final SubscriptionService subscriptions;
    private final SuspendedOrganizations suspended;
    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final AnnonceDossierMatchRepository matches;
    private final DossierMatchingService matching;
    private final PropertyPitchService pitches;
    private final DayListService dayList;
    private final AgentsService agents;
    private final FollowUpPlans plans;
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public AgentWorker(
            AgentQueue queue,
            AiProposals proposals,
            AiProposalRepository rows,
            AiSettings settings,
            EntitlementService features,
            SubscriptionService subscriptions,
            SuspendedOrganizations suspended,
            DossierRepository dossiers,
            AnnonceRepository annonces,
            AnnonceDossierMatchRepository matches,
            DossierMatchingService matching,
            PropertyPitchService pitches,
            DayListService dayList,
            AgentsService agents,
            FollowUpPlans plans,
            JdbcTemplate jdbc,
            EntityManager em,
            PlatformTransactionManager transactions,
            ObjectMapper json) {
        this.queue = queue;
        this.proposals = proposals;
        this.rows = rows;
        this.settings = settings;
        this.features = features;
        this.subscriptions = subscriptions;
        this.suspended = suspended;
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.matches = matches;
        this.matching = matching;
        this.pitches = pitches;
        this.dayList = dayList;
        this.agents = agents;
        this.plans = plans;
        this.jdbc = jdbc;
        this.em = em;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.json = json;
    }

    // ------------------------------------------------------------------ événements

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onMessage(ApiEvent event) {
        if (!ApiEvent.MESSAGE_RECEIVED.equals(event.type())
                || !(event.data().get("dossierId") instanceof Long dossierId)) {
            return;
        }
        guard(
                "message reçu",
                () -> {
                    inOrg(
                            event.orgId(),
                            () -> {
                                plans.received(event.orgId(), dossierId);
                                return true;
                            });
                    if (open(event.orgId())) {
                        queue.add(
                                event.orgId(),
                                dossierId,
                                AgentQueue.Kind.READ_CRITERIA,
                                LocalDateTime.now().plusMinutes(GROUP_MINUTES));
                    }
                });
    }

    /** Dossier clos ou annonce retirée : ce qui attendait n'a plus de sens. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRecordChanged(RecordChangedEvent e) {
        if (e.created() || !(e.changed("status") || e.changed("archivedAt"))) {
            return;
        }
        if (e.kind() == RecordChangedEvent.Kind.DOSSIER) {
            guard(
                    "dossier modifié",
                    () ->
                            tx.executeWithoutResult(
                                    s -> {
                                        boolean live =
                                                dossiers.findById(e.id())
                                                        .filter(AgentWorker::live)
                                                        .isPresent();
                                        if (live && e.changed("status"))
                                            plans.halt(e.orgId(), e.id(), "STAGE_CHANGED");
                                        if (!live) {
                                            plans.closeFor(e.orgId(), e.id());
                                            queue.drop(e.orgId(), e.id(), "Dossier clos");
                                            dismiss(
                                                    rows.findByOrgIdAndDossierIdAndStatus(
                                                            e.orgId(),
                                                            e.id(),
                                                            AiProposal.PROPOSED));
                                        }
                                    }));
        } else if (e.kind() == RecordChangedEvent.Kind.ANNONCE) {
            guard(
                    "annonce modifiée",
                    () ->
                            tx.executeWithoutResult(
                                    s -> {
                                        if (!published(e.orgId(), e.id())) {
                                            dismiss(
                                                    rows.findByOrgIdAndAnnonceIdAndStatus(
                                                            e.orgId(),
                                                            e.id(),
                                                            AiProposal.PROPOSED));
                                        }
                                    }));
        }
    }

    private void dismiss(List<AiProposal> list) {
        LocalDateTime now = LocalDateTime.now();
        for (AiProposal p : list) {
            p.setStatus(AiProposal.DISMISSED);
            p.setDecidedAt(now);
            p.setUpdatedAt(now);
            rows.save(p);
        }
    }

    // ------------------------------------------------------------------ tâches planifiées

    /**
     * Clients sans nouvelles depuis 3 jours, même règle que « Relances ». L'agent IA « Suivi des
     * leads » allumé, chacun reçoit un plan de suivi à valider, écrit depuis les modèles : aucun
     * appel à un modèle d'IA, donc l'annexe IA n'est pas exigée. Éteint, la file prépare le
     * brouillon de relance, comme avant.
     */
    @Scheduled(cron = "${atlas.ai.queue.silent-cron:0 10 6 * * *}")
    public void queueSilentClients() {
        LocalDateTime now = LocalDateTime.now();
        for (String org : organizations()) {
            guard(
                    "clients silencieux de " + org,
                    () -> {
                        if (agents.running(org, AgentKey.FOLLOW_UP)) {
                            // Un dossier qui échoue ne prive pas les autres de leur plan.
                            for (Dossier d : inOrg(org, () -> silentBuyers(org, now))) {
                                guard(
                                        "plan de suivi du dossier " + d.getId(),
                                        () -> inOrg(org, () -> plans.propose(d, now)));
                            }
                            return;
                        }
                        if (!open(org)) {
                            return;
                        }
                        List<Long> ids =
                                inOrg(
                                        org,
                                        () ->
                                                silentBuyers(org, now).stream()
                                                        .filter(d -> !alreadyProposed(d))
                                                        .map(Dossier::getId)
                                                        .toList());
                        ids.forEach(id -> queue.add(org, id, AgentQueue.Kind.DRAFT_FOLLOW_UP, now));
                    });
        }
    }

    private List<Dossier> silentBuyers(String org, LocalDateTime now) {
        return dayList.silentClients(org, now, SILENT_MAX).stream()
                .filter(d -> DossierWorkflowCatalog.isBuyer(d.getCaseType()))
                .toList();
    }

    /** Une relance par silence : rien de neuf depuis la dernière proposition, pas de seconde. */
    private boolean alreadyProposed(Dossier d) {
        LocalDateTime last = lastActivity(d);
        return rows.findFirstByOrgIdAndDossierIdAndKindOrderByIdDesc(
                        d.getOrgId(), d.getId(), AiProposal.FOLLOW_UP)
                .filter(p -> last == null || p.getCreatedAt().isAfter(last))
                .isPresent();
    }

    private LocalDateTime lastActivity(Dossier d) {
        LocalDateTime last =
                em.createQuery(
                                "SELECT MAX(a.createdAt) FROM ActivityEntity a WHERE a.dossier = :d",
                                LocalDateTime.class)
                        .setParameter("d", d)
                        .getSingleResult();
        return last == null ? d.getCreatedAt() : last;
    }

    private List<String> organizations() {
        return jdbc.queryForList(
                "SELECT org_id FROM organization WHERE suspended_at IS NULL", String.class);
    }

    @Scheduled(
            fixedDelayString = "${atlas.ai.queue.delay-ms:60000}",
            initialDelayString = "${atlas.ai.queue.initial-delay-ms:90000}")
    public void tick() {
        run(LocalDateTime.now());
    }

    /** Traite ce qui est dû ; rend le nombre de travaux pris. */
    public int run(LocalDateTime now) {
        int taken = 0;
        for (Long id : queue.due(now)) {
            AgentQueue.Task t = queue.lease(id, now);
            if (t == null) {
                continue;
            }
            taken++;
            try {
                process(t, now);
            } catch (RuntimeException e) {
                log.warn("Travail d'IA {} à reprendre ({})", id, e.getClass().getSimpleName());
                queue.retry(t, "Panne : " + e.getClass().getSimpleName(), now);
            }
        }
        return taken;
    }

    private void process(AgentQueue.Task t, LocalDateTime now) {
        if (!open(t.orgId())) {
            queue.done(t, "IA coupée ou agence fermée");
            return;
        }
        Dossier dossier =
                inOrg(
                        t.orgId(),
                        () ->
                                dossiers.findById(t.dossierId())
                                        .filter(AgentWorker::live)
                                        .orElse(null));
        if (dossier == null || !DossierWorkflowCatalog.isBuyer(dossier.getCaseType())) {
            queue.done(t, "Dossier clos ou sans recherche");
            return;
        }
        switch (t.kind()) {
            case READ_CRITERIA -> readCriteria(t, now);
            case DRAFT_FOLLOW_UP -> draftFollowUp(t, now);
        }
    }

    private void readCriteria(AgentQueue.Task t, LocalDateTime now) {
        if (!queue.reserveCall(t, now)) {
            return;
        }
        Optional<CriteriaSuggestionResponse> found;
        try {
            found = inOrg(t.orgId(), () -> matching.suggestCriteria(t.dossierId()));
        } catch (IllegalArgumentException e) {
            queue.done(t, "Rien à lire");
            return;
        }
        if (found.isEmpty()) {
            queue.retry(t, "Service d'IA indisponible", now);
            return;
        }
        TypeReference<Map<String, Object>> map = new TypeReference<>() {};
        Map<String, Object> content = json.convertValue(found.get(), map);
        Boolean proposed =
                inOrg(
                        t.orgId(),
                        () -> {
                            Map<String, Object> current =
                                    matching.getCriteria(t.dossierId())
                                            .map(c -> json.convertValue(c, map))
                                            .orElse(Map.of());
                            Map<String, Object> fresh =
                                    onlyNew(asMap(content.get("suggestion")), current);
                            if (fresh.isEmpty() || dismissedBefore(t, fresh)) {
                                return false;
                            }
                            content.put("suggestion", fresh);
                            for (String k : List.of("evidence", "levels")) {
                                Map<String, Object> m = new LinkedHashMap<>(asMap(content.get(k)));
                                m.keySet().retainAll(fresh.keySet());
                                content.put(k, m);
                            }
                            proposals.propose(
                                    t.orgId(),
                                    t.dossierId(),
                                    AiProposal.CRITERIA,
                                    "Critères lus dans les derniers messages du client",
                                    content,
                                    null);
                            return true;
                        });
        queue.done(t, Boolean.TRUE.equals(proposed) ? "Proposé" : "Rien de nouveau");
    }

    private boolean dismissedBefore(AgentQueue.Task t, Map<String, Object> fresh) {
        return rows
                .findByOrgIdAndDossierIdAndStatus(t.orgId(), t.dossierId(), AiProposal.DISMISSED)
                .stream()
                .filter(p -> AiProposal.CRITERIA.equals(p.getKind()))
                .anyMatch(p -> stored(fresh).equals(stored(proposals.read(p).get("suggestion"))));
    }

    /** Comme la base l'a gardé : un même nombre n'a pas deux types. */
    private JsonNode stored(Object value) {
        try {
            return json.readTree(json.writeValueAsString(value));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private void draftFollowUp(AgentQueue.Task t, LocalDateTime now) {
        AnnonceDossierMatch match =
                inOrg(
                        t.orgId(),
                        () ->
                                matches.findFirstByOrgIdAndDossierIdAndPitchedAtIsNotNullOrderByPitchedAtDesc(
                                                t.orgId(), t.dossierId())
                                        .filter(m -> published(t.orgId(), m.getAnnonceId()))
                                        .orElse(null));
        if (match != null && !queue.reserveCall(t, now)) {
            return;
        }
        Map<String, Object> content = new LinkedHashMap<>();
        if (match != null) {
            PitchDraftResponse draft =
                    inOrg(
                            t.orgId(),
                            () ->
                                    pitches.draft(
                                            match.getAnnonceId(),
                                            match.getId(),
                                            null,
                                            "WHATSAPP",
                                            PropertyPitchService.PURPOSE_FOLLOW_UP));
            content.put("message", draft.message());
            content.put("language", draft.language());
            content.put("channel", draft.channel());
            content.put("engine", draft.engine());
            content.put("matchId", match.getId());
        }
        tx.executeWithoutResult(
                s ->
                        proposals.propose(
                                t.orgId(),
                                t.dossierId(),
                                AiProposal.FOLLOW_UP,
                                match != null
                                        ? "Sans nouvelles du client depuis au moins 3 jours, après"
                                                + " l'envoi d'un bien"
                                        : "Sans nouvelles du client depuis au moins 3 jours. Aucun"
                                                + " bien en ligne ne lui a été proposé",
                                content,
                                match == null ? null : match.getAnnonceId()));
        queue.done(t, "Proposé");
    }

    // ------------------------------------------------------------------ règles

    /** L'agence a allumé l'IA, garde le module, et peut écrire. */
    private boolean open(String org) {
        return org != null
                && settings.available(org)
                && features.isEnabled(org, Feature.MODULE_ASSISTANT)
                && !suspended.isSuspended(org)
                && subscriptions.access(org).canWrite();
    }

    private static boolean live(Dossier d) {
        return d.getArchivedAt() == null
                && d.getStatus() != DossierStatus.WON
                && d.getStatus() != DossierStatus.LOST;
    }

    private boolean published(String org, Long annonceId) {
        return annonces.findById(annonceId)
                .filter(a -> org.equals(a.getOrgId()))
                .filter(
                        a ->
                                AnnonceStatus.normalize(a.getStatus())
                                        == AnnonceStatus.normalize(AnnonceStatus.PUBLISHED))
                .isPresent();
    }

    /** Ce que le dossier ne dit pas déjà ; dans une liste, seulement les valeurs ajoutées. */
    static Map<String, Object> onlyNew(Map<String, Object> read, Map<String, Object> current) {
        Map<String, Object> out = new LinkedHashMap<>();
        read.forEach(
                (k, v) -> {
                    if ("empty".equals(k)) {
                        return; // DossierSearchCriteria.isEmpty(), pas un critère
                    }
                    Object known = current.get(k);
                    if (v instanceof List<?> values) {
                        List<Object> added = new ArrayList<>(values);
                        if (known instanceof List<?> l) {
                            added.removeAll(l);
                        }
                        if (!added.isEmpty()) {
                            out.put(k, added);
                        }
                    } else if (v instanceof Number n && known instanceof Number m) {
                        if (Math.abs(n.doubleValue() - m.doubleValue()) > 0.5) {
                            out.put(k, v);
                        }
                    } else if (v != null && !v.equals(known)) {
                        out.put(k, v);
                    }
                });
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    /** Une tâche de fond n'a ni agence ni filtre : les deux sont posés ici, puis retirés. */
    private <T> T inOrg(String org, Supplier<T> work) {
        return tx.execute(
                s -> {
                    String previous = TenantContext.getOrgId();
                    TenantContext.setOrgId(org);
                    em.unwrap(Session.class).enableFilter("orgIdFilter").setParameter("orgId", org);
                    try {
                        return work.get();
                    } finally {
                        if (previous == null) {
                            TenantContext.clear();
                        } else {
                            TenantContext.setOrgId(previous);
                        }
                    }
                });
    }

    /** Un problème ici ne gêne jamais l'enregistrement qui l'a déclenché. */
    private static void guard(String what, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            log.warn("File de l'IA, {} : {}", what, e.getMessage());
        }
    }
}
