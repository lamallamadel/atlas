package com.example.backend.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.AuditAction;
import com.example.backend.entity.enums.AuditEntityType;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.support.WhatsAppTemplates;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, UC-AGT1 : l'écran Agents IA de l'agence. L'administrateur allume et éteint, le manager
 * lit, l'agent et le comptable sont refusés, l'équipe Atlas n'allume jamais à la place de l'agence.
 *
 * <p>Cas sans objet pour ces routes : objet d'une autre agence et « mes dossiers seulement » (les
 * routes ne portent aucun identifiant de ligne, l'agence vient de l'en-tête vérifié par le garde
 * d'organisation ; l'étanchéité entre deux agences est vérifiée dans {@link
 * #oneAgencySwitchingOnChangesNothingForAnother}).
 */
@BackendE2ETest
class AgentsBackendE2ETest extends BaseBackendE2ETest {

    private static final String URL = "/api/v1/agents";
    private static final String A = "ORG-AGT-A";
    private static final String B = "ORG-AGT-B";
    private static final String ESSENTIEL = "ORG-AGT-ESSENTIEL";
    private static final String PLATFORM = "ORG-AGT-ATLAS";

    @Autowired private AgencyStates agencies;
    @Autowired private AgentsService agents;
    @Autowired private OrganizationSettingsRepository settings;
    @Autowired private AuditEventRepository audit;
    @Autowired private OrganizationRepository organizations;
    @Autowired private WhatsAppProviderConfigRepository whatsapp;
    @Autowired private WhatsAppTemplates approvedTemplates;
    @Autowired private AgencySubscriptionRepository subscriptions;
    @Autowired private AgencyPlan agencyPlan;

    @BeforeEach
    void agency() {
        agencies.active(A);
        agencies.active(B);
    }

    @Test
    void trialIsMandatoryForThePortalAndRestrictedToManagers() throws Exception {
        for (String role : List.of("ACCOUNTANT", "AGENT"))
            mockMvc.perform(
                            post(URL + "/portal/test-runs")
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, "u-1", role)))
                    .andExpect(status().isForbidden());
        change(A, "portal", "{\"ai\":true}", "ADMIN").andExpect(status().isConflict());
        read(A, "ADMIN").andExpect(jsonPath("$.agents[0].ai").value(false));
    }

    private ResultActions read(String orgId, String... roles) throws Exception {
        return mockMvc.perform(
                get(URL).header(TENANT_HEADER, orgId).with(asUser(orgId, "u-" + roles[0], roles)));
    }

    private ResultActions change(String orgId, String key, String body, String... roles)
            throws Exception {
        return mockMvc.perform(
                put(URL + "/" + key)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + roles[0], roles))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions switchOn(String orgId, String key) throws Exception {
        return change(orgId, key, "{\"enabled\":true}", "ADMIN");
    }

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    /** Section {@code agents} telle qu'elle est dans la base ; null = rien d'écrit. */
    private Object stored(String orgId) {
        List<Map<String, Object>> rows = settings.findSettingsMap(orgId);
        return rows.isEmpty() || rows.get(0) == null ? null : rows.get(0).get("agents");
    }

    private List<AuditEventEntity> events(String orgId) {
        return audit.findAll().stream()
                .filter(e -> orgId.equals(e.getOrgId()))
                .filter(e -> e.getEntityType() == AuditEntityType.ORGANIZATION)
                .filter(e -> e.getDiff() != null && e.getDiff().containsKey("agent"))
                .toList();
    }

    private void linkWhatsApp(String orgId) {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(orgId);
        c.setPhoneNumberId("wa-" + orgId);
        c.setApiKeyEncrypted("k");
        c.setApiSecretEncrypted("s");
        c.setWebhookSecretEncrypted("w");
        c.setEnabled(true);
        whatsapp.saveAndFlush(c);
    }

    /** CA-AGT-001 : une agence sans réglage voit quatre agents IA éteints et la carte Atlas IA. */
    @Test
    void anAgencyWithNoSettingSeesItsFourAgentsOff() throws Exception {
        read(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.support").value(false))
                .andExpect(jsonPath("$.suspended").value(false))
                .andExpect(jsonPath("$.readOnly").value(false))
                .andExpect(jsonPath("$.atlasIa").value(true))
                .andExpect(
                        jsonPath("$.agents[*].key")
                                .value(contains("PORTAL", "FOLLOW_UP", "VALUATION", "SYNDICATION")))
                .andExpect(jsonPath("$.agents[*].state").value(everyItem(is("OFF"))))
                .andExpect(jsonPath("$.agents[*].enabled").value(everyItem(is(false))))
                .andExpect(jsonPath("$.agents[0].name").value("Assistant du portail"))
                .andExpect(jsonPath("$.agents[0].blockers").value(empty()))
                // Lot 1 : seul l'assistant du portail s'essaie.
                .andExpect(
                        jsonPath("$.agents[*].preview").value(contains(true, false, false, false)))
                // Éteinte, la carte nomme déjà ce que l'agent IA attendra.
                .andExpect(jsonPath("$.agents[1].blockers").value(contains("WHATSAPP_NOT_LINKED")))
                // L'assistant du portail compte ses fenêtres et ses visiteurs transmis (lot 2) ;
                // ce qui n'est pas encore compté vaut null, jamais zéro.
                .andExpect(jsonPath("$.agents[0].figures").value(hasSize(3)))
                .andExpect(jsonPath("$.agents[0].figures[0].value").value(0))
                .andExpect(jsonPath("$.agents[0].figures[1].value").value(0))
                .andExpect(jsonPath("$.agents[0].figures[2].value").value(nullValue()))
                // Suivi des leads : les plans proposés se comptent (lot 5.1), le reste attend.
                .andExpect(jsonPath("$.agents[1].figures[0].code").value("PLANS_PROPOSED"))
                .andExpect(jsonPath("$.agents[1].figures[0].value").value(0))
                .andExpect(jsonPath("$.agents[1].figures[1].value").value(0))
                .andExpect(jsonPath("$.agents[1].figures[2].value").value(0))
                .andExpect(jsonPath("$.agents[1].todo").value(nullValue()))
                .andExpect(jsonPath("$.agents[0].todo").value(nullValue()))
                // Essai : quotas du niveau Agence pour trois utilisateurs.
                .andExpect(jsonPath("$.consumption.plan").value(nullValue()))
                .andExpect(jsonPath("$.consumption.aiRequests.used").value(0))
                .andExpect(jsonPath("$.consumption.aiRequests.limit").value(1500))
                .andExpect(jsonPath("$.consumption.messages.used").value(0))
                .andExpect(jsonPath("$.consumption.messages.limit").value(300));
        for (AgentKey k : AgentKey.values()) {
            assertThat(agents.running(A, k)).as(k.name()).isFalse();
        }
        assertThat(stored(A)).isNull();
    }

    /**
     * CA-AGT-002 : WhatsApp non relié, l'administrateur allume le suivi des leads ; sa décision est
     * gardée et la carte passe En attente, puis l'agent IA démarre seul quand le prérequis est
     * levé.
     */
    @Test
    void followUpSwitchedOnWithoutWhatsAppWaitsThenStartsByItself() throws Exception {
        switchOn(A, "follow_up")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WAITING"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.blockers").value(contains("WHATSAPP_NOT_LINKED")));
        assertThat(agents.running(A, AgentKey.FOLLOW_UP)).isFalse();

        linkWhatsApp(A);
        read(A, "ADMIN")
                .andExpect(jsonPath("$.agents[1].state").value("WAITING"))
                .andExpect(
                        jsonPath("$.agents[1].blockers").value(contains("TEMPLATE_NOT_APPROVED")));
        assertThat(agents.running(A, AgentKey.FOLLOW_UP)).isFalse();

        approvedTemplates.approve(A, "closing_condition_reminder");
        read(A, "ADMIN")
                .andExpect(jsonPath("$.agents[1].state").value("ON_NO_AI"))
                .andExpect(jsonPath("$.agents[1].blockers").value(empty()));
        assertThat(agents.running(A, AgentKey.FOLLOW_UP)).isTrue();
        // L'IA n'a pas été demandée : aucun appel à un modèle.
        assertThat(agents.aiAllowed(A, AgentKey.FOLLOW_UP)).isFalse();
    }

    /** EX-AGT-003 : hors du forfait, la carte est Bloquée et l'allumage répond 409 sans écrire. */
    @Test
    void anAgentOutsideThePlanIsBlockedAndCannotBeSwitchedOn() throws Exception {
        agencies.agency(ESSENTIEL);
        AgencySubscriptionEntity sub = new AgencySubscriptionEntity();
        sub.setOrgId(ESSENTIEL);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setPlan(Plan.ESSENTIEL);
        sub.setBillingPeriod(BillingPeriod.MONTHLY);
        sub.setTrialEndsAt(LocalDateTime.now().minusDays(10));
        sub.setPaidUntil(LocalDateTime.now().plusDays(20));
        subscriptions.saveAndFlush(sub);
        agencyPlan.forget(ESSENTIEL);
        try {
            read(ESSENTIEL, "ADMIN")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.consumption.plan").value("Essentiel"))
                    .andExpect(jsonPath("$.agents[0].state").value("OFF"))
                    .andExpect(jsonPath("$.agents[1].state").value("BLOCKED"))
                    .andExpect(jsonPath("$.agents[1].blockers").value(contains("PLAN")))
                    .andExpect(jsonPath("$.agents[1].planRequired").value("Agence"))
                    .andExpect(jsonPath("$.agents[2].state").value("BLOCKED"))
                    .andExpect(jsonPath("$.agents[3].state").value("OFF"));

            refused(switchOn(ESSENTIEL, "follow_up"), 409, "AGENT_BLOCKED")
                    .andExpect(jsonPath("$.detail").value(containsString("PLAN")));
            assertThat(stored(ESSENTIEL)).isNull();
            assertThat(events(ESSENTIEL)).isEmpty();

            // L'assistant du portail est dans tous les niveaux.
            switchOn(ESSENTIEL, "portal")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.state").value("ON_NO_AI"));
        } finally {
            agencyPlan.forget(ESSENTIEL);
        }
    }

    /** CA-AGT-003 : le manager lit sans écrire ; l'agent et le comptable sont refusés partout. */
    @Test
    void onlyTheAdminSwitchesTheManagerReads() throws Exception {
        read(A, "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.agents").value(hasSize(4)));
        change(A, "portal", "{\"enabled\":true}", "MANAGER").andExpect(status().isForbidden());

        for (String role : List.of("AGENT", "ACCOUNTANT", "OWNER")) {
            read(A, role).andExpect(status().isForbidden());
            change(A, "portal", "{\"enabled\":true}", role).andExpect(status().isForbidden());
        }
        assertThat(stored(A)).isNull();
        assertThat(events(A)).isEmpty();
        assertThat(agents.running(A, AgentKey.PORTAL)).isFalse();
    }

    /** 400 et 404 : rien n'est écrit. */
    @Test
    void anEmptyChangeOrAnUnknownAgentWritesNothing() throws Exception {
        refused(change(A, "portal", "{}", "ADMIN"), 400, "AGENT_SETTINGS");
        refused(change(A, "inconnu", "{\"enabled\":true}", "ADMIN"), 404, "AGENT_UNKNOWN");
        assertThat(stored(A)).isNull();
        assertThat(events(A)).isEmpty();
    }

    /**
     * CA-AGT-007 : allumé puis éteint, deux événements d'audit portent l'auteur, la date et l'agent
     * IA ; rejouer la même demande n'en ajoute pas.
     */
    @Test
    void onThenOffLeavesTwoAuditEventsAndAReplayNone() throws Exception {
        switchOn(A, "portal")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ON_NO_AI"))
                .andExpect(jsonPath("$.changedByName").value("u-ADMIN"))
                .andExpect(jsonPath("$.changedAt").isNotEmpty());
        assertThat(agents.running(A, AgentKey.PORTAL)).isTrue();
        switchOn(A, "portal").andExpect(status().isOk());

        change(A, "PORTAL", "{\"enabled\":false}", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("OFF"));
        change(A, "portal", "{\"enabled\":false}", "ADMIN").andExpect(status().isOk());
        assertThat(agents.running(A, AgentKey.PORTAL)).isFalse();

        read(A, "MANAGER")
                .andExpect(jsonPath("$.agents[0].state").value("OFF"))
                .andExpect(jsonPath("$.agents[0].changedByName").value("u-ADMIN"));
        List<AuditEventEntity> events = events(A);
        assertThat(events)
                .extracting(AuditEventEntity::getAction)
                .containsExactly(AuditAction.ACTIVATE, AuditAction.DEACTIVATE);
        Long orgRow = organizations.findByOrgId(A).map(OrganizationEntity::getId).orElseThrow();
        for (AuditEventEntity e : events) {
            assertThat(e.getUserId()).isEqualTo("u-ADMIN");
            assertThat(e.getCreatedAt()).isNotNull();
            assertThat(e.getEntityId()).isEqualTo(orgRow);
            assertThat(e.getDiff())
                    .containsEntry("agent", "PORTAL")
                    .containsEntry("field", "enabled");
        }
    }

    /** Étanchéité : ce qu'une agence allume ne change rien pour une autre. */
    @Test
    void oneAgencySwitchingOnChangesNothingForAnother() throws Exception {
        switchOn(A, "portal").andExpect(status().isOk());

        read(B, "ADMIN").andExpect(jsonPath("$.agents[0].state").value("OFF"));
        assertThat(agents.running(B, AgentKey.PORTAL)).isFalse();
        assertThat(stored(B)).isNull();
        assertThat(events(B)).isEmpty();
        // Un jeton de A ne passe pas l'en-tête de B.
        mockMvc.perform(get(URL).header(TENANT_HEADER, B).with(asUser(A, "u-ADMIN", "ADMIN")))
                .andExpect(status().isForbidden());
    }

    /**
     * CA-AGT-055, R-AGT-23 et R-AGT-25 : l'équipe Atlas n'entre pas sans accès support ; avec, elle
     * lit et n'écrit pas. Dans sa propre organisation non plus, elle n'allume pas d'agent IA.
     */
    @Test
    void theAtlasTeamReadsThroughSupportAccessAndNeverSwitches() throws Exception {
        agencies.agency(PLATFORM);
        String[] atlas = {"SUPER_ADMIN", "ADMIN"};
        ResultActions closedRead =
                mockMvc.perform(
                        get(URL).header(TENANT_HEADER, A).with(asUser(PLATFORM, "atlas-1", atlas)));
        closedRead
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_ACCESS_REQUIRED"));
        atlasChange(A).andExpect(status().isForbidden());

        mockMvc.perform(
                        post("/api/v1/admin/support-access")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "atlas-1", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "orgId",
                                                        A,
                                                        "reason",
                                                        "Vérifier l'écran Agents IA avec"
                                                                + " l'agence"))))
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(get(URL).header(TENANT_HEADER, A).with(asUser(PLATFORM, "atlas-1", atlas)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.support").value(true))
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.agents").value(hasSize(4)));
        atlasChange(A)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SUPPORT_READ_ONLY"));
        refused(atlasChange(PLATFORM), 403, "AGENT_ADMIN_ONLY");

        assertThat(stored(A)).isNull();
        assertThat(stored(PLATFORM)).isNull();
        assertThat(events(A)).isEmpty();
    }

    private ResultActions atlasChange(String orgId) throws Exception {
        return mockMvc.perform(
                put(URL + "/portal")
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(PLATFORM, "atlas-1", "SUPER_ADMIN", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"));
    }

    /** CA-AGT-057 : module coupé, ni lecture ni écriture ; un seul coupé, sa carte disparaît. */
    @Test
    void aClosedModuleHasNoCardAndRefusesEveryCall() throws Exception {
        agencies.moduleOff(A, Feature.MODULE_AGENT_VALUATION);
        try {
            read(A, "ADMIN")
                    .andExpect(status().isOk())
                    .andExpect(
                            jsonPath("$.agents[*].key")
                                    .value(contains("PORTAL", "FOLLOW_UP", "SYNDICATION")));
            refused(switchOn(A, "valuation"), 403, "FEATURE_DISABLED");
            assertThat(agents.running(A, AgentKey.VALUATION)).isFalse();

            for (AgentKey k : AgentKey.values()) {
                agencies.moduleOff(A, k.feature());
            }
            refused(read(A, "ADMIN"), 403, "FEATURE_DISABLED");
            refused(read(A, "MANAGER"), 403, "FEATURE_DISABLED");
            refused(switchOn(A, "portal"), 403, "FEATURE_DISABLED");
            assertThat(stored(A)).isNull();
            assertThat(events(A)).isEmpty();
        } finally {
            for (AgentKey k : AgentKey.values()) {
                agencies.moduleOn(A, k.feature());
            }
        }
    }

    private ResultActions history(String orgId, String key, String... roles) throws Exception {
        return mockMvc.perform(
                get(URL + "/" + key + "/history")
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + roles[0], roles)));
    }

    /**
     * EX-AGT-010 : l'historique d'un agent IA rend ses allumages et ses extinctions, du plus récent
     * au plus ancien, sans ceux d'un autre agent IA ni d'une autre agence. L'administrateur et le
     * manager le lisent ; l'agent et le comptable sont refusés.
     */
    @Test
    void theHistoryListsTheSwitchesOfThisAgentNewestFirst() throws Exception {
        history(A, "portal", "ADMIN").andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        switchOn(A, "portal").andExpect(status().isOk());
        change(A, "portal", "{\"enabled\":false}", "ADMIN").andExpect(status().isOk());
        switchOn(A, "syndication").andExpect(status().isOk());
        switchOn(B, "portal").andExpect(status().isOk());

        history(A, "portal", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].change").value(contains("SWITCHED_OFF", "SWITCHED_ON")))
                .andExpect(jsonPath("$[0].at").isNotEmpty())
                .andExpect(jsonPath("$[0].by").value("u-ADMIN"));
        history(A, "syndication", "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].change").value(contains("SWITCHED_ON")));
        history(A, "valuation", "ADMIN").andExpect(jsonPath("$").isEmpty());
        history(B, "portal", "ADMIN")
                .andExpect(jsonPath("$[*].change").value(contains("SWITCHED_ON")));

        for (String role : List.of("AGENT", "ACCOUNTANT", "OWNER")) {
            history(A, "portal", role).andExpect(status().isForbidden());
        }
        refused(history(A, "inconnu", "ADMIN"), 404, "AGENT_UNKNOWN");
        agencies.moduleOff(A, Feature.MODULE_AGENT_PORTAL);
        try {
            refused(history(A, "portal", "ADMIN"), 403, "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_PORTAL);
        }
    }

    /**
     * EX-AGT-122 et R-AGT-24 : en lecture seule, un agent IA déjà allumé s'arrête, les cartes sont
     * Bloquées et l'écriture répond 402 ; ce qui était réglé reste.
     */
    @Test
    void aReadOnlyAgencyStopsItsAgentsAndKeepsItsSettings() throws Exception {
        switchOn(A, "portal").andExpect(status().isOk());
        Object before = stored(A);

        agencies.readOnly(A);
        try {
            assertThat(agents.running(A, AgentKey.PORTAL)).isFalse();
            read(A, "ADMIN")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.readOnly").value(true))
                    .andExpect(jsonPath("$.agents[*].state").value(everyItem(is("BLOCKED"))))
                    .andExpect(jsonPath("$.agents[0].enabled").value(true))
                    .andExpect(jsonPath("$.agents[0].blockers").value(contains("READ_ONLY")));
            refused(switchOn(A, "syndication"), 402, "SUBSCRIPTION_READ_ONLY");
            assertThat(stored(A)).isEqualTo(before);
        } finally {
            agencies.active(A);
        }
        assertThat(agents.running(A, AgentKey.PORTAL)).isTrue();
    }

    /** EX-AGT-122 : suspendue, l'agence n'a plus d'agent IA au travail et son écran est fermé. */
    @Test
    void aSuspendedAgencyHasNoRunningAgent() throws Exception {
        switchOn(A, "portal").andExpect(status().isOk());
        OrganizationEntity org = organizations.findByOrgId(A).orElseThrow();
        org.setSuspendedAt(LocalDateTime.now());
        organizations.saveAndFlush(org);

        assertThat(agents.running(A, AgentKey.PORTAL)).isFalse();
        read(A, "ADMIN")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"));
        switchOn(A, "syndication")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORG_SUSPENDED"));
    }

    /**
     * EX-AGT-040 : le plafond du jour de l'assistant du portail. Sans réglage il vaut 200 ;
     * l'administrateur le règle entre 10 et 2 000, le changement est relu, tracé une fois, et
     * rejoué il n'écrit rien. Le manager le lit sans le régler ; l'agence voisine garde le sien.
     */
    @Test
    void theAdminSetsTheDailyCapOfThePortalAssistant() throws Exception {
        read(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[0].key").value("PORTAL"))
                .andExpect(jsonPath("$.agents[0].settings.dailyCap").value(200))
                .andExpect(jsonPath("$.agents[1].settings").isEmpty());
        assertThat(agents.portalDailyCap(A)).isEqualTo(200);

        change(A, "portal", "{\"settings\":{\"dailyCap\":150}}", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.dailyCap").value(150))
                // Régler n'allume pas.
                .andExpect(jsonPath("$.enabled").value(false));

        read(A, "MANAGER").andExpect(jsonPath("$.agents[0].settings.dailyCap").value(150));
        assertThat(agents.portalDailyCap(A)).isEqualTo(150);
        assertThat(events(A)).hasSize(1);
        history(A, "portal", "MANAGER")
                .andExpect(jsonPath("$[*].change").value(contains("DAILY_CAP")))
                .andExpect(jsonPath("$[0].value").value("150"))
                .andExpect(jsonPath("$[0].by").value("u-ADMIN"));

        // Rejeu : même valeur, rien de plus.
        change(A, "portal", "{\"settings\":{\"dailyCap\":150}}", "ADMIN")
                .andExpect(status().isOk());
        assertThat(events(A)).hasSize(1);

        // Allumer ensuite garde le réglage.
        switchOn(A, "portal").andExpect(jsonPath("$.settings.dailyCap").value(150));
        assertThat(agents.portalDailyCap(A)).isEqualTo(150);

        // L'agence voisine n'a rien reçu.
        read(B, "ADMIN").andExpect(jsonPath("$.agents[0].settings.dailyCap").value(200));
        assertThat(stored(B)).isNull();
    }

    /** Un plafond hors bornes, mal écrit ou posé sur un autre agent IA : 400, rien n'est écrit. */
    @Test
    void anInvalidDailyCapWritesNothing() throws Exception {
        for (String body :
                List.of(
                        "{\"settings\":{\"dailyCap\":9}}",
                        "{\"settings\":{\"dailyCap\":2001}}",
                        "{\"settings\":{\"dailyCap\":12.5}}",
                        "{\"settings\":{\"dailyCap\":\"beaucoup\"}}",
                        "{\"settings\":{\"dailyCap\":null}}",
                        "{\"settings\":{\"inconnu\":1}}",
                        "{\"settings\":{}}",
                        // Un réglage refusé annule aussi l'allumage demandé avec lui.
                        "{\"enabled\":true,\"settings\":{\"dailyCap\":5}}")) {
            refused(change(A, "portal", body, "ADMIN"), 400, "AGENT_SETTINGS");
        }
        refused(
                change(A, "follow_up", "{\"settings\":{\"dailyCap\":150}}", "ADMIN"),
                400,
                "AGENT_SETTINGS");

        assertThat(stored(A)).isNull();
        assertThat(events(A)).isEmpty();
        assertThat(agents.portalDailyCap(A)).isEqualTo(200);
    }

    /**
     * Le plafond se règle comme l'interrupteur : l'administrateur de l'agence seul (R-AGT-23),
     * jamais en lecture seule, jamais module coupé. Un refus n'écrit rien.
     */
    @Test
    void onlyTheAdminOfAWritableAgencySetsTheDailyCap() throws Exception {
        onlyTheAdminOfAWritableAgencySets("{\"settings\":{\"dailyCap\":150}}");
    }

    /** Les langues se règlent comme le plafond. */
    @Test
    void onlyTheAdminOfAWritableAgencyChoosesTheLanguages() throws Exception {
        onlyTheAdminOfAWritableAgencySets("{\"settings\":{\"arabic\":false}}");
        assertThat(agents.portalArabic(A)).isTrue();
    }

    private void onlyTheAdminOfAWritableAgencySets(String setting) throws Exception {
        for (String role : List.of("MANAGER", "AGENT", "ACCOUNTANT")) {
            change(A, "portal", setting, role).andExpect(status().isForbidden());
        }
        // L'équipe Atlas ne règle pas à la place de l'agence.
        change(A, "portal", setting, "SUPER_ADMIN", "ADMIN").andExpect(status().isForbidden());

        agencies.readOnly(A);
        try {
            refused(change(A, "portal", setting, "ADMIN"), 402, "SUBSCRIPTION_READ_ONLY");
        } finally {
            agencies.active(A);
        }
        agencies.moduleOff(A, Feature.MODULE_AGENT_PORTAL);
        try {
            refused(change(A, "portal", setting, "ADMIN"), 403, "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_PORTAL);
        }

        assertThat(stored(A)).isNull();
        assertThat(events(A)).isEmpty();
    }

    /**
     * EX-AGT-047 : les langues de l'assistant du portail sur le domaine de l'agence. Le français ne
     * se retire pas ; l'arabe est proposé sans réglage. L'administrateur le retire ou le remet, le
     * changement est relu, tracé une fois, et rejoué il n'écrit rien. Le plafond du jour ne bouge
     * pas ; l'agence voisine garde ses langues.
     */
    @Test
    void theAdminChoosesTheLanguagesOfThePortalAssistant() throws Exception {
        read(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[0].key").value("PORTAL"))
                .andExpect(jsonPath("$.agents[0].settings.arabic").value(true));
        assertThat(agents.portalArabic(A)).isTrue();

        change(A, "portal", "{\"settings\":{\"arabic\":false}}", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.arabic").value(false))
                .andExpect(jsonPath("$.settings.dailyCap").value(200))
                // Régler n'allume pas.
                .andExpect(jsonPath("$.enabled").value(false));

        read(A, "MANAGER").andExpect(jsonPath("$.agents[0].settings.arabic").value(false));
        assertThat(agents.portalArabic(A)).isFalse();
        assertThat(agents.portalDailyCap(A)).isEqualTo(200);
        assertThat(events(A)).hasSize(1);
        history(A, "portal", "MANAGER")
                .andExpect(jsonPath("$[*].change").value(contains("ARABIC_OFF")))
                .andExpect(jsonPath("$[0].by").value("u-ADMIN"));

        // Rejeu : même valeur, rien de plus.
        change(A, "portal", "{\"settings\":{\"arabic\":false}}", "ADMIN")
                .andExpect(status().isOk());
        assertThat(events(A)).hasSize(1);

        // Allumer ensuite garde le réglage ; régler le plafond aussi.
        switchOn(A, "portal").andExpect(jsonPath("$.settings.arabic").value(false));
        change(A, "portal", "{\"settings\":{\"dailyCap\":150}}", "ADMIN")
                .andExpect(jsonPath("$.settings.arabic").value(false))
                .andExpect(jsonPath("$.settings.dailyCap").value(150));
        assertThat(agents.portalArabic(A)).isFalse();

        // Les deux réglages ensemble : deux lignes de trace.
        int before = events(A).size();
        change(A, "portal", "{\"settings\":{\"dailyCap\":120,\"arabic\":true}}", "ADMIN")
                .andExpect(jsonPath("$.settings.arabic").value(true))
                .andExpect(jsonPath("$.settings.dailyCap").value(120));
        assertThat(events(A)).hasSize(before + 2);
        assertThat(agents.portalArabic(A)).isTrue();
        history(A, "portal", "ADMIN")
                .andExpect(jsonPath("$[*].change").value(hasItems("ARABIC_ON", "ARABIC_OFF")));

        // L'agence voisine n'a rien reçu.
        read(B, "ADMIN").andExpect(jsonPath("$.agents[0].settings.arabic").value(true));
        assertThat(stored(B)).isNull();
    }

    /** Une langue mal écrite, inconnue, ou posée sur un autre agent IA : 400, rien n'est écrit. */
    @Test
    void anInvalidLanguageChoiceWritesNothing() throws Exception {
        for (String body :
                List.of(
                        "{\"settings\":{\"arabic\":\"non\"}}",
                        "{\"settings\":{\"arabic\":0}}",
                        "{\"settings\":{\"arabic\":null}}",
                        // Le français ne se retire pas : ce n'est pas un réglage.
                        "{\"settings\":{\"french\":false}}",
                        // Un réglage refusé annule aussi celui qui l'accompagne.
                        "{\"settings\":{\"dailyCap\":150,\"arabic\":\"non\"}}")) {
            refused(change(A, "portal", body, "ADMIN"), 400, "AGENT_SETTINGS");
        }
        refused(
                change(A, "follow_up", "{\"settings\":{\"arabic\":false}}", "ADMIN"),
                400,
                "AGENT_SETTINGS");

        assertThat(stored(A)).isNull();
        assertThat(events(A)).isEmpty();
        assertThat(agents.portalArabic(A)).isTrue();
        assertThat(agents.portalDailyCap(A)).isEqualTo(200);
    }
}
