package com.example.backend.followup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.ai.AgentWorker;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.support.WhatsAppTemplates;
import com.example.backend.util.DbTime;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * SF-33, lot 5.1 : le plan de suivi est proposé à la place du brouillon de relance, lu dans «
 * Relances et visites » et dans le dossier, et écarté par un membre. Aucun message n'est mis en
 * file. Vraies transactions (la tâche de fond ouvre les siennes) : les agences d'essai sont
 * effacées après chaque test.
 *
 * <p>Cas sans objet : « 400, rien n'est écrit » pour {@code POST …/dismiss}, qui ne reçoit aucun
 * corps ; le seul paramètre refusé est l'état demandé à la liste (lecture).
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FollowUpPlanBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SUIVI-A";
    private static final String B = "ORG-SUIVI-B";
    private static final String NADIA = "nadia-suivi";
    private static final String KARIM = "karim-suivi";
    private static final String LIST = "/api/v1/follow-up-plans";

    @Autowired private FollowUpPlans service;
    @Autowired private AgentWorker worker;
    @Autowired private AgentsService agents;
    @Autowired private AgencyStates agencies;
    @Autowired private DossierRepository dossiers;
    @Autowired private ConsentementRepository consents;
    @Autowired private MessageRepository messages;
    @Autowired private WhatsAppProviderConfigRepository whatsapp;
    @Autowired private WhatsAppTemplates approvedTemplates;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void seed() throws Exception {
        agencies.active(A);
        agencies.active(B);
        followUp(A, true);
    }

    @AfterEach
    void erase() {
        agencies.erase(A);
        agencies.erase(B);
    }

    // ------------------------------------------------------------------ préparation

    /** Suivi des leads allumé : WhatsApp relié, un modèle approuvé, puis l'interrupteur. */
    private void followUp(String org, boolean on) throws Exception {
        if (on && whatsapp.findByOrgId(org).isEmpty()) {
            WhatsAppProviderConfig c = new WhatsAppProviderConfig();
            c.setOrgId(org);
            c.setPhoneNumberId("wa-" + org);
            c.setApiKeyEncrypted("k");
            c.setApiSecretEncrypted("s");
            c.setWebhookSecretEncrypted("w");
            c.setEnabled(true);
            whatsapp.saveAndFlush(c);
            approvedTemplates.approve(org, WhatsAppTemplateCatalog.PLAN_FIRST);
        }
        mockMvc.perform(
                        put("/api/v1/agents/follow_up")
                                .header(TENANT_HEADER, org)
                                .with(asUser(org, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
        assertThat(agents.running(org, AgentKey.FOLLOW_UP)).isEqualTo(on);
    }

    /** Client acheteur sans nouvelles depuis 5 jours, suivi par {@code agent}. */
    private Dossier silent(String org, String agent, String locale) {
        Dossier d = new Dossier();
        d.setOrgId(org);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName("Salma Suivi");
        d.setLeadPhone("+212677" + System.nanoTime() % 1_000_000);
        d.setLeadEmail("salma.suivi@example.test");
        d.setStatus(DossierStatus.QUALIFIED);
        d.setStatusCode("CRM_QUALIFIED");
        d.setAssignedTo(agent);
        d.setAssignedToName("Nadia");
        d.setLocale(locale);
        d = dossiers.save(d);
        Object old = DbTime.toDb(LocalDateTime.now().minusDays(5));
        jdbc.update("UPDATE dossier SET created_at = ? WHERE id = ?", old, d.getId());
        jdbc.update("UPDATE activity SET created_at = ? WHERE dossier_id = ?", old, d.getId());
        return d;
    }

    private void consent(Dossier d, ConsentementChannel channel, ConsentementType type) {
        consent(d, channel, type, ConsentementStatus.GRANTED);
    }

    private void consent(
            Dossier d,
            ConsentementChannel channel,
            ConsentementType type,
            ConsentementStatus status) {
        ConsentementEntity c = new ConsentementEntity();
        c.setOrgId(d.getOrgId());
        c.setDossier(d);
        c.setChannel(channel);
        c.setConsentType(type);
        c.setStatus(status);
        consents.save(c);
    }

    /** Client silencieux qui accepte le suivi de sa demande par WhatsApp. */
    private Dossier followable(String org, String agent) {
        Dossier d = silent(org, agent, "fr_MA");
        consent(d, ConsentementChannel.WHATSAPP, ConsentementType.TRANSACTIONNEL);
        return d;
    }

    private long planOf(Dossier d) {
        return jdbc.queryForObject(
                "SELECT MAX(id) FROM follow_up_plan WHERE dossier_id = ?", Long.class, d.getId());
    }

    private List<String> plans(String org) {
        return jdbc.queryForList(
                "SELECT status || ':' || COALESCE(stop_reason, '') || ':' || COALESCE(open_key,"
                        + " '') FROM follow_up_plan WHERE org_id = ? ORDER BY id",
                String.class,
                org);
    }

    private List<String> steps(long planId) {
        return jdbc.queryForList(
                "SELECT position || ':J+' || delay_days || ':' || channel || ':' || category ||"
                        + " ':' || template_name || ':' || status FROM follow_up_step WHERE"
                        + " plan_id = ? ORDER BY position",
                String.class,
                planId);
    }

    private int count(String table, String org) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE org_id = ?", Integer.class, org);
    }

    private void restrict(boolean on) throws Exception {
        mockMvc.perform(
                        put("/api/v1/team/settings")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private ResultActions list(String org, String user, String role, String query)
            throws Exception {
        return mockMvc.perform(
                get(LIST + query).header(TENANT_HEADER, org).with(asUser(org, user, role)));
    }

    private ResultActions ofDossier(String org, String user, String role, long dossierId)
            throws Exception {
        return mockMvc.perform(
                get("/api/v1/dossiers/" + dossierId + "/follow-up-plan")
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, user, role)));
    }

    private ResultActions dismiss(String org, String user, String role, long planId)
            throws Exception {
        return mockMvc.perform(
                post(LIST + "/" + planId + "/dismiss")
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, user, role)));
    }

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    // ------------------------------------------------------------------ proposition

    /**
     * CA-AGT-028, 029, 036 et la part « délais par défaut » de CA-AGT-040 : un plan proposé, aucun
     * brouillon, aucun message en file, aucune étape « autres biens » sans accord de prospection.
     */
    @Test
    void dispatchOnceAndRevokeBeforeDelivery() throws Exception {
        Dossier d = silent(A, NADIA, "fr_MA");
        consent(d, ConsentementChannel.EMAIL, ConsentementType.TRANSACTIONNEL);
        worker.queueSilentClients();
        long id = planOf(d);
        mockMvc.perform(
                        post(LIST + "/" + id + "/validate")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT")))
                .andExpect(status().isOk());
        var at =
                LocalDate.now(FollowUpPlans.MOROCCO)
                        .plusDays(8)
                        .with(
                                java.time.temporal.TemporalAdjusters.nextOrSame(
                                        java.time.DayOfWeek.MONDAY))
                        .atTime(11, 0);
        try {
            com.example.backend.util.TenantContext.setOrgId(A);
            service.dispatch(A, id, at);
            service.dispatch(A, id, at);
            assertThat(count("outbound_message", A)).isEqualTo(1);
            service.halt(A, d.getId(), "VISIT");
            assertThat(
                            jdbc.queryForObject(
                                    "select status from outbound_message where org_id=?",
                                    String.class,
                                    A))
                    .isEqualTo("CANCELLED");
        } finally {
            com.example.backend.util.TenantContext.clear();
        }
    }

    @Test
    void editValidateAndStopWithoutSendingEarly() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long id = planOf(d);
        String url = LIST + "/" + id;
        mockMvc.perform(
                        put(url + "/steps/1")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\" \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        put(url + "/steps/1")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\"Bonjour Nadia\"}"))
                .andExpect(status().isOk());
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(jsonPath("$.plan.steps[0].text").value("Bonjour Nadia"));
        mockMvc.perform(
                        post(url + "/validate")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, KARIM, "ADMIN")))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        post(url + "/validate")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, KARIM, "AGENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        post(url + "/validate")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        mockMvc.perform(
                        post(url + "/validate")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT")))
                .andExpect(status().isConflict());
        assertThat(count("outbound_message", A)).isZero();
        mockMvc.perform(
                        post(url + "/stop")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT")))
                .andExpect(status().isNoContent());
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(jsonPath("$.plan.status").value("STOPPED"))
                .andExpect(jsonPath("$.plan.stopReason").value("MEMBER"));
        assertThat(count("outbound_message", A)).isZero();
    }

    @Test
    void stopWithdrawsBothWhatsAppConsentsWithoutTouchingAnotherAgency() throws Exception {
        Dossier d = followable(A, NADIA);
        consent(d, ConsentementChannel.WHATSAPP, ConsentementType.MARKETING);
        worker.queueSilentClients();
        long id = planOf(d);
        mockMvc.perform(
                        post(LIST + "/" + id + "/validate")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT")))
                .andExpect(status().isOk());
        service.unsubscribe(B, d.getLeadPhone());
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(jsonPath("$.plan.status").value("ACTIVE"));
        service.unsubscribe(A, d.getLeadPhone());
        service.unsubscribe(A, d.getLeadPhone());
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(jsonPath("$.plan.stopReason").value("STOP"));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from consentement where org_id=? and dossier_id=? and status='REVOKED'",
                                Integer.class,
                                A,
                                d.getId()))
                .isEqualTo(2);
    }

    @Test
    void aSilentClientGetsAPlanInsteadOfADraftAndNothingIsQueued() throws Exception {
        Dossier d = followable(A, NADIA);

        worker.queueSilentClients();
        worker.run(LocalDateTime.now().plusSeconds(1));

        assertThat(plans(A)).containsExactly("PROPOSED::" + A + ":" + d.getId());
        long plan = planOf(d);
        assertThat(steps(plan))
                .containsExactly(
                        "1:J+1:WHATSAPP:FOLLOW_UP:lead_follow_up_1:PLANNED",
                        "2:J+3:WHATSAPP:FOLLOW_UP:lead_follow_up_2:PLANNED",
                        "3:J+14:WHATSAPP:FOLLOW_UP:lead_follow_up_last:PLANNED");
        assertThat(count("agent_task", A)).as("aucun brouillon de relance").isZero();
        assertThat(count("ai_proposal", A)).isZero();
        assertThat(count("outbound_message", A)).as("rien n'est en file").isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM follow_up_step WHERE plan_id = ? AND (due_at"
                                        + " IS NOT NULL OR outbound_message_id IS NOT NULL)",
                                Integer.class,
                                plan))
                .as("aucune échéance avant la validation")
                .isZero();

        // Un seul plan ouvert par dossier : la tâche du lendemain n'en ajoute pas.
        worker.queueSilentClients();
        assertThat(plans(A)).hasSize(1);

        LocalDate today = LocalDate.now(FollowUpPlans.MOROCCO);
        list(A, NADIA, "AGENT", "?mine=true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.plans", hasSize(1)))
                .andExpect(jsonPath("$.plans[0].id").value((int) plan))
                .andExpect(jsonPath("$.plans[0].dossierId").value(d.getId().intValue()))
                .andExpect(jsonPath("$.plans[0].clientName").value("Salma Suivi"))
                .andExpect(jsonPath("$.plans[0].agentName").value("Nadia"))
                .andExpect(jsonPath("$.plans[0].status").value("PROPOSED"))
                .andExpect(jsonPath("$.plans[0].language").value("fr"))
                .andExpect(jsonPath("$.plans[0].steps[*].delayDays").value(contains(1, 3, 14)))
                .andExpect(
                        jsonPath("$.plans[0].steps[0].dueOn")
                                .value(
                                        FollowSchedule.due(today.atStartOfDay(), 1)
                                                .toLocalDate()
                                                .toString()))
                .andExpect(
                        jsonPath("$.plans[0].steps[2].dueOn")
                                .value(
                                        FollowSchedule.due(today.atStartOfDay(), 14)
                                                .toLocalDate()
                                                .toString()))
                // Texte du modèle, rempli avec le dossier, sans IA (EX-AGT-075).
                .andExpect(
                        jsonPath("$.plans[0].steps[0].text")
                                .value(
                                        "Bonjour Salma, je reviens vers vous au sujet de votre"
                                                + " demande pour « votre projet immobilier »."
                                                + " Souhaitez-vous que je vous propose un créneau"
                                                + " de visite ? Nadia, de Agence "
                                                + A
                                                + ", reste à votre disposition."));
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.plan.id").value((int) plan))
                .andExpect(jsonPath("$.plan.steps", hasSize(3)));

        // EX-AGT-006 : la carte de l'écran Agents IA compte ce qui attend.
        mockMvc.perform(
                        get("/api/v1/agents")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[1].key").value("FOLLOW_UP"))
                .andExpect(jsonPath("$.agents[1].todo").value(1))
                .andExpect(jsonPath("$.agents[1].figures[0].code").value("PLANS_PROPOSED"))
                .andExpect(jsonPath("$.agents[1].figures[0].value").value(1))
                .andExpect(jsonPath("$.agents[1].figures[1].value").value(0))
                .andExpect(jsonPath("$.agents[1].figures[2].value").value(0));
    }

    /** EX-AGT-069 : l'étape « autres biens » n'existe qu'avec l'accord de prospection. */
    @Test
    void prospectingConsentAddsTheOtherListingsStepAndEmailClosesThePlan() throws Exception {
        Dossier d = silent(A, NADIA, "ar_MA");
        consent(d, ConsentementChannel.WHATSAPP, ConsentementType.TRANSACTIONNEL);
        consent(d, ConsentementChannel.WHATSAPP, ConsentementType.MARKETING);
        consent(d, ConsentementChannel.EMAIL, ConsentementType.TRANSACTIONNEL);

        worker.queueSilentClients();

        assertThat(steps(planOf(d)))
                .containsExactly(
                        "1:J+1:WHATSAPP:FOLLOW_UP:lead_follow_up_1:PLANNED",
                        "2:J+3:WHATSAPP:FOLLOW_UP:lead_follow_up_2:PLANNED",
                        "3:J+7:WHATSAPP:OTHER_LISTINGS:lead_other_listings:PLANNED",
                        "4:J+14:EMAIL:FOLLOW_UP:lead_follow_up_last:PLANNED");
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plan.language").value("ar"))
                .andExpect(jsonPath("$.plan.steps[0].text").value(containsString("مرحبا Salma")));
    }

    /** R-AGT-15 : sans accord « suivi de la demande », ni plan ni brouillon. */
    @Test
    void aClientWithoutFollowUpConsentGetsNoPlan() throws Exception {
        Dossier none = silent(A, NADIA, "fr_MA");
        Dossier refused = silent(A, NADIA, "fr_MA");
        consent(
                refused,
                ConsentementChannel.WHATSAPP,
                ConsentementType.TRANSACTIONNEL,
                ConsentementStatus.REVOKED);
        Dossier onlyProspecting = silent(A, NADIA, "fr_MA");
        consent(onlyProspecting, ConsentementChannel.WHATSAPP, ConsentementType.MARKETING);

        worker.queueSilentClients();

        assertThat(plans(A)).isEmpty();
        assertThat(count("agent_task", A)).isZero();
        ofDossier(A, NADIA, "AGENT", none.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.plan").value(nullValue()));
    }

    /** CA-AGT-028, seconde moitié, et CA-AGT-062 côté serveur : éteint, le brouillon revient. */
    @Test
    void switchedOffTheDraftComesBackAndAnOldPlanStaysReadable() throws Exception {
        Dossier planned = followable(A, NADIA);
        worker.queueSilentClients();
        assertThat(plans(A)).hasSize(1);

        followUp(A, false);
        agencies.aiOn(A);
        Dossier later = followable(A, NADIA);
        worker.queueSilentClients();

        assertThat(plans(A)).as("aucun nouveau plan").hasSize(1);
        assertThat(
                        jdbc.queryForList(
                                "SELECT kind || ':' || dossier_id FROM agent_task WHERE org_id = ?"
                                        + " ORDER BY dossier_id",
                                String.class,
                                A))
                .containsExactly(
                        "DRAFT_FOLLOW_UP:" + planned.getId(), "DRAFT_FOLLOW_UP:" + later.getId());
        ofDossier(A, NADIA, "AGENT", planned.getId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.plan.status").value("PROPOSED"));
        list(A, NADIA, "AGENT", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.plans", hasSize(1)));
    }

    // ------------------------------------------------------------------ écarter

    /** 204 puis l'état relu ; rejouer répond 409 et n'écrit rien ; le plan ne revient pas seul. */
    @Test
    void aMemberDismissesThePlanOnceAndItDoesNotComeBackByItself() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long plan = planOf(d);

        dismiss(A, NADIA, "AGENT", plan).andExpect(status().isNoContent());

        assertThat(plans(A)).containsExactly("DISMISSED:MEMBER:");
        Map<String, Object> row =
                jdbc.queryForMap(
                        "SELECT stopped_by, stopped_at FROM follow_up_plan WHERE id = ?", plan);
        assertThat(row.get("stopped_by")).isEqualTo(NADIA);
        assertThat(row.get("stopped_at")).isNotNull();
        assertThat(count("outbound_message", A)).isZero();

        refused(dismiss(A, NADIA, "AGENT", plan), 409, "PLAN_NOT_PROPOSED");
        assertThat(plans(A)).containsExactly("DISMISSED:MEMBER:");

        list(A, NADIA, "AGENT", "").andExpect(jsonPath("$.plans", hasSize(0)));
        list(A, NADIA, "AGENT", "?status=dismissed")
                .andExpect(jsonPath("$.plans", hasSize(1)))
                .andExpect(jsonPath("$.plans[0].stopReason").value("MEMBER"))
                .andExpect(jsonPath("$.plans[0].steps[*].dueOn").value(everyItem(nullValue())));
        ofDossier(A, NADIA, "AGENT", d.getId())
                .andExpect(jsonPath("$.plan.status").value("DISMISSED"));

        // Le client n'a rien reçu de neuf : Atlas ne propose pas d'autre plan.
        worker.queueSilentClients();
        assertThat(plans(A)).hasSize(1);
        assertThat(count("agent_task", A)).isZero();

        // L'agence lui écrit de nouveau, il se tait encore : un nouveau plan est proposé.
        MessageEntity m = new MessageEntity();
        m.setOrgId(A);
        m.setDossier(d);
        m.setDirection(MessageDirection.OUTBOUND);
        m.setChannel(MessageChannel.WHATSAPP);
        m.setContent("Bonjour, le bien est toujours libre.");
        m.setTimestamp(LocalDateTime.now().plusSeconds(5));
        messages.save(m);
        worker.queueSilentClients();
        assertThat(plans(A))
                .containsExactly("DISMISSED:MEMBER:", "PROPOSED::" + A + ":" + d.getId());
    }

    /** R-AGT-14 : un dossier clos n'a plus de plan en attente. */
    @Test
    void closingTheCaseDismissesItsProposedPlan() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();

        mockMvc.perform(
                        patch("/api/v1/dossiers/" + d.getId() + "/status")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, NADIA, "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":\"PRICE_TOO_HIGH\"}"))
                .andExpect(status().isOk());

        assertThat(plans(A)).containsExactly("DISMISSED:CASE_CLOSED:");
        list(A, NADIA, "AGENT", "").andExpect(jsonPath("$.plans", hasSize(0)));
    }

    // ------------------------------------------------------------------ frontières

    /** CA-AGT-029 : « mes dossiers » s'applique à la liste, à la lecture et au refus. */
    @Test
    void anAgentLimitedToHisCasesNeitherReadsNorDismissesAColleaguesPlan() throws Exception {
        Dossier mine = followable(A, NADIA);
        Dossier his = followable(A, KARIM);
        worker.queueSilentClients();
        long hisPlan = planOf(his);

        restrict(true);
        try {
            list(A, NADIA, "AGENT", "")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.plans", hasSize(1)))
                    .andExpect(jsonPath("$.plans[0].dossierId").value(mine.getId().intValue()));
            ofDossier(A, NADIA, "AGENT", his.getId()).andExpect(status().isNotFound());
            dismiss(A, NADIA, "AGENT", hisPlan).andExpect(status().isNotFound());
            assertThat(plans(A)).allMatch(p -> p.startsWith("PROPOSED:"));

            list(A, KARIM, "AGENT", "")
                    .andExpect(jsonPath("$.plans[*].id").value(contains((int) hisPlan)));
            // « Mes clients » : le manager ne suit aucun de ces dossiers.
            list(A, "u-manager", "MANAGER", "?mine=true")
                    .andExpect(jsonPath("$.plans", hasSize(0)));
            list(A, "u-manager", "MANAGER", "").andExpect(jsonPath("$.plans", hasSize(2)));
            list(A, "u-admin", "ADMIN", "").andExpect(jsonPath("$.plans", hasSize(2)));
            ofDossier(A, "u-manager", "MANAGER", his.getId()).andExpect(status().isOk());
            dismiss(A, "u-manager", "MANAGER", hisPlan).andExpect(status().isNoContent());
        } finally {
            restrict(false);
        }
    }

    /** Une autre agence ne voit ni n'écarte le plan : 404, rien ne change. */
    @Test
    void anotherAgencyGetsNotFound() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long plan = planOf(d);

        list(B, "u-admin-b", "ADMIN", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plans", hasSize(0)));
        ofDossier(B, "u-admin-b", "ADMIN", d.getId()).andExpect(status().isNotFound());
        dismiss(B, "u-admin-b", "ADMIN", plan).andExpect(status().isNotFound());
        dismiss(A, NADIA, "AGENT", 999_999_999L).andExpect(status().isNotFound());
        assertThat(plans(A)).containsExactly("PROPOSED::" + A + ":" + d.getId());
    }

    /** Le comptable n'a pas accès aux dossiers : 403 sur les trois routes. */
    @Test
    void theAccountantIsRefused() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long plan = planOf(d);

        list(A, "u-compta", "ACCOUNTANT", "").andExpect(status().isForbidden());
        ofDossier(A, "u-compta", "ACCOUNTANT", d.getId()).andExpect(status().isForbidden());
        dismiss(A, "u-compta", "ACCOUNTANT", plan).andExpect(status().isForbidden());
        assertThat(plans(A)).containsExactly("PROPOSED::" + A + ":" + d.getId());
    }

    /** Lecture seule : le plan se lit, le refus répond 402 et n'écrit rien ; rien n'est proposé. */
    @Test
    void aReadOnlyAgencyReadsButNeitherDismissesNorGetsNewPlans() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long plan = planOf(d);
        Dossier later = followable(A, NADIA);

        agencies.readOnly(A);
        try {
            refused(dismiss(A, NADIA, "AGENT", plan), 402, "SUBSCRIPTION_READ_ONLY");
            worker.queueSilentClients();
            assertThat(plans(A)).containsExactly("PROPOSED::" + A + ":" + d.getId());
            assertThat(count("agent_task", A)).isZero();
            ofDossier(A, NADIA, "AGENT", d.getId())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(false))
                    .andExpect(jsonPath("$.plan.status").value("PROPOSED"));
        } finally {
            agencies.active(A);
        }
        assertThat(later.getId()).isNotNull();
    }

    /** Module fermé pour l'agence : 403 {@code FEATURE_DISABLED}, et rien n'est proposé. */
    @Test
    void aClosedModuleRefusesTheThreeRoutes() throws Exception {
        Dossier d = followable(A, NADIA);
        worker.queueSilentClients();
        long plan = planOf(d);
        Dossier later = followable(A, NADIA);

        agencies.moduleOff(A, Feature.MODULE_AGENT_FOLLOW_UP);
        try {
            refused(list(A, NADIA, "AGENT", ""), 403, "FEATURE_DISABLED");
            refused(ofDossier(A, NADIA, "AGENT", d.getId()), 403, "FEATURE_DISABLED");
            refused(dismiss(A, NADIA, "AGENT", plan), 403, "FEATURE_DISABLED");
            worker.queueSilentClients();
            assertThat(plans(A)).containsExactly("PROPOSED::" + A + ":" + d.getId());
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_FOLLOW_UP);
        }
        assertThat(later.getId()).isNotNull();
    }

    @Test
    void anUnknownStatusIsRefused() throws Exception {
        refused(list(A, NADIA, "AGENT", "?status=envoye"), 400, "PLAN_STATUS_UNKNOWN");
        list(A, NADIA, "AGENT", "?status=active")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plans", hasSize(0)));
        assertThat(is(0).matches(plans(A).size())).isTrue();
    }
}
