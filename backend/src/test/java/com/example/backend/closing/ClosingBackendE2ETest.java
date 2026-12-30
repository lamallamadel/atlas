package com.example.backend.closing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.loader.DemoSeedLoader;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Dernier kilomètre : liste de conditions, tâches liées, rappels, projet de compromis. */
@BackendE2ETest
class ClosingBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-CLOSING";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ClosingService closing;
    @Autowired private ClosingReminderService reminders;
    @Autowired private ClosingConditionRepository conditions;
    @Autowired private DossierRepository dossiers;
    @Autowired private TaskRepository tasks;
    @Autowired private DataSource dataSource;
    @Autowired private WhatsAppProviderConfigRepository whatsAppConfigs;
    @Autowired private com.example.backend.support.WhatsAppTemplates approvedTemplates;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.example.backend.support.AgencyStates agencyStates;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private <T extends MockHttpServletRequestBuilder> T as(T builder, String org, String... roles) {
        builder.header(TENANT_HEADER, org);
        builder.with(jwtWithRoles(org, roles));
        return builder;
    }

    private Dossier dossier() {
        TenantContext.setOrgId(ORG);
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Karim Benjelloun")
                        .withLeadPhone("+212661223344")
                        .withCaseType("CRM_LEAD_BUY")
                        .withStatus(DossierStatus.APPOINTMENT)
                        .persist();
        d.setAssignedTo("agent-closing");
        d.setLeadEmail("karim@exemple.ma");
        return dossiers.saveAndFlush(d);
    }

    private List<TaskEntity> tasksOf(Dossier d) {
        return tasks.findAll().stream().filter(t -> d.getId().equals(t.getDossierId())).toList();
    }

    @Test
    void compromiseSigned_setsTheStartingList_withATaskPerCondition() {
        Dossier d = dossier();
        // « Compromis signé » n'existe que dans le workflow des mandats.
        d.setCaseType("CRM_MANDATE_SALE");
        d.setLeadId(null);
        d.setStatusCode(ClosingService.COMPROMISE_SIGNED);
        // L'écouteur travaille après validation, dans sa propre transaction : le test appelle son
        // cœur dans la transaction du test.
        closing.startList(d);

        List<ClosingConditionEntity> list =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId());
        assertThat(list)
                .extracting(ClosingConditionEntity::getCode)
                .containsExactlyElementsOf(ClosingService.codes());
        assertThat(list.get(0).getDueDate()).isEqualTo(LocalDate.now().plusDays(45));
        assertThat(tasksOf(d))
                .hasSize(list.size())
                .allMatch(t -> "agent-closing".equals(t.getAssignedTo()));

        // Une seconde transition ne double pas la liste.
        closing.startList(d);
        assertThat(conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()))
                .hasSize(list.size());
    }

    @Test
    void conditions_followTheAgent_andTheirTasks() throws Exception {
        Dossier d = dossier();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing";

        String body =
                mockMvc.perform(
                                as(post(base + "/init"), ORG, "PRO")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"compromiseDate\":\"2026-12-01\",\"includeLoan\":false}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.conditions.length()").value(6))
                        .andExpect(jsonPath("$.conditions[0].code").value("LAND_TITLE"))
                        .andExpect(jsonPath("$.conditions[0].dueDate").value("2026-12-16"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        mockMvc.perform(as(post(base + "/init"), ORG, "PRO")).andExpect(status().isConflict());

        JsonNode first = objectMapper.readTree(body).get("conditions").get(0);
        long id = first.get("id").asLong();
        long taskId = first.get("taskId").asLong();

        mockMvc.perform(
                        as(patch("/api/v1/closing/conditions/" + id), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"dueDate\":\"2026-12-20\"}"))
                .andExpect(status().isOk());
        assertThat(tasks.findById(taskId).orElseThrow().getDueDate().toLocalDate())
                .isEqualTo(LocalDate.of(2026, 12, 20));

        mockMvc.perform(
                        as(patch("/api/v1/closing/conditions/" + id), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"MET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending").value(5));
        assertThat(tasks.findById(taskId).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.COMPLETED);

        String added =
                mockMvc.perform(
                                as(post(base + "/conditions"), ORG, "PRO")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"label\":\"Accord de la banque sur la"
                                                    + " mainlevée\",\"party\":\"SELLER\",\"dueDate\":\"2027-01-10\",\"remindClient\":true}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.conditions.length()").value(7))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode custom = objectMapper.readTree(added).get("conditions").get(6);
        assertThat(custom.get("code").asText()).isEqualTo("CUSTOM");
        mockMvc.perform(
                        as(
                                delete("/api/v1/closing/conditions/" + custom.get("id").asLong()),
                                ORG,
                                "PRO"))
                .andExpect(jsonPath("$.conditions.length()").value(6));
        assertThat(tasks.findById(custom.get("taskId").asLong()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.CANCELLED);

        mockMvc.perform(
                        as(patch("/api/v1/closing/conditions/" + id), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"MAYBE\"}"))
                .andExpect(status().isBadRequest());
        // Une autre agence ne voit pas le dossier.
        mockMvc.perform(as(get(base), "ORG-OTHER", "PRO")).andExpect(status().isNotFound());
    }

    @Test
    void reminders_needTheClientsConsent() {
        Dossier d = dossier();
        closing.initialize(
                d.getId(), new ClosingService.InitBody(LocalDate.now().minusDays(38), true));
        // Prêt : échéance à J+45, soit dans 7 jours — pas d'accord « suivi du dossier ».
        ClosingConditionEntity loan =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).get(0);
        assertThat(loan.getCode()).isEqualTo("LOAN");
        assertThat(loan.getDueDate()).isEqualTo(LocalDate.now().plusDays(7));
        assertThat(
                        conditions.findByStatusAndRemindClientTrueAndDueDateIn(
                                ClosingConditionEntity.PENDING,
                                List.of(LocalDate.now().plusDays(7), LocalDate.now().plusDays(2))))
                .extracting(ClosingConditionEntity::getId)
                .contains(loan.getId());
        assertThat(reminders.remind(loan.getId(), LocalDate.now())).isFalse();
        assertThat(loan.getReminderIssue()).isEqualTo(ClosingReminderService.NO_CONSENT);
        assertThat(loan.getLastReminderAt()).isNotNull();
        assertThat(
                        ClosingReminderService.message(
                                "Karim", loan.getLabel(), "9 décembre 2026", "Agence"))
                .isEqualTo(
                        "Bonjour Karim, rappel de Agence : « Obtention du prêt immobilier par"
                            + " l'acquéreur » est attendu pour le 9 décembre 2026. Si c'est déjà"
                            + " fait, répondez simplement à ce message.");
    }

    private void whatsApp() {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(ORG);
        c.setPhoneNumberId("wa-" + ORG);
        c.setApiKeyEncrypted("k");
        c.setApiSecretEncrypted("s");
        c.setWebhookSecretEncrypted("w");
        c.setEnabled(true);
        whatsAppConfigs.save(c);
        approvedTemplates.approve(ORG, ClosingReminderService.TEMPLATE);
    }

    /** Un envoi doit remplir exactement les variables du modèle fourni dans sa langue. */
    private static void fillsTheTemplate(OutboundMessageEntity m) {
        Object language = m.getPayloadJson().get("language");
        List<?> components = (List<?>) m.getPayloadJson().get("components");
        assertThat((List<?>) ((Map<?, ?>) components.get(0)).get("parameters"))
                .hasSameSizeAs(
                        WhatsAppTemplateCatalog.versions(m.getTemplateCode()).stream()
                                .filter(e -> e.language().equals(language))
                                .findFirst()
                                .orElseThrow()
                                .fields());
    }

    @Test
    void aWhatsAppReminderFillsTheProvidedTemplate() {
        Dossier d = dossier();
        whatsApp();
        testDataBuilder
                .consentementBuilder()
                .withOrgId(ORG)
                .withDossier(d)
                .withChannel(ConsentementChannel.WHATSAPP)
                .withConsentType(ConsentementType.TRANSACTIONNEL)
                .withStatus(ConsentementStatus.GRANTED)
                .persist();
        closing.initialize(
                d.getId(), new ClosingService.InitBody(LocalDate.now().minusDays(38), true));
        ClosingConditionEntity loan =
                conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).get(0);

        assertThat(reminders.remind(loan.getId(), LocalDate.now()))
                .as(loan.getReminderIssue())
                .isTrue();

        OutboundMessageEntity sent = outbound.findByDossierId(d.getId()).get(0);
        assertThat(sent.getTemplateCode()).isEqualTo(ClosingReminderService.TEMPLATE);
        fillsTheTemplate(sent);
    }

    @Test
    void draft_fromTheDemoMandate_isMoroccanAndListsWhatIsMissing() throws Exception {
        Connection c = DataSourceUtils.getConnection(dataSource);
        DemoSeedLoader.execute(c);
        String org = "DEMO-CASAPRESTIGE";
        Long dossierId =
                jdbc.queryForObject(
                        "SELECT m.dossier_id FROM mandate m JOIN property p ON p.id = m.property_id"
                                + " WHERE p.title = 'Appartement haut standing Anfa'",
                        Long.class);
        String base = "/api/v1/dossiers/" + dossierId + "/closing";

        String body =
                mockMvc.perform(as(get(base + "/draft"), org, "PRO"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode draft = objectMapper.readTree(body);
        String text = draft.get("sections").toString();
        assertThat(text)
                .contains("3 850 000 MAD (trois millions huit cent cinquante mille dirhams)")
                .contains("avance de 385 000 MAD (trois cent quatre-vingt-cinq mille dirhams)")
                .contains("TF 30211/C")
                .contains("160 m²")
                .contains("2 % du prix, soit 77\u00a0000\u00a0MAD, à la charge du vendeur")
                .doesNotContain("€");
        assertThat(draft.get("missing").toString())
                .contains("Nom de l'acquéreur")
                .contains("CIN et adresse du vendeur")
                .contains("Notaire ou adoul");
        assertThat(draft.get("warnings").toString()).contains("Particulier, achat sans crédit");
        assertThat(draft.get("notice").asText()).contains("notaire ou l'adoul");

        // Enregistré dans les documents du dossier, texte échappé.
        mockMvc.perform(as(post(base + "/draft/document"), org, "PRO"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value(CompromisDraftService.CATEGORY))
                .andExpect(jsonPath("$.contentType").value("text/html"));
        CompromisDraftService.Draft hostile =
                new CompromisDraftService.Draft(
                        "<script>x</script>", "n", List.of(), List.of(), List.of());
        assertThat(CompromisDraftService.html(hostile)).doesNotContain("<script>x");
    }

    // ---------- lot T4 : cas obligatoires des routes d'écriture ----------

    @Test
    void initAndDraftDocument_onlyForTheAgency_writable_withTheModule() throws Exception {
        Dossier d = dossier();
        TenantContext.clear();
        String base = "/api/v1/dossiers/" + d.getId() + "/closing";
        String other = "ORG-CLOSING-OTHER";
        String json = "{\"compromiseDate\":\"2026-12-01\",\"includeLoan\":true}";

        // Autre agence : le dossier n'existe pas pour elle (rien n'est créé chez A).
        mockMvc.perform(
                        as(post(base + "/init"), other, "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(post(base + "/draft/document"), other, "ADMIN"))
                .andExpect(status().isNotFound());
        // Propriétaire particulier : refusé.
        mockMvc.perform(as(post(base + "/init"), ORG, "OWNER")).andExpect(status().isForbidden());
        // Date illisible : 400, pas 500.
        mockMvc.perform(
                        as(post(base + "/init"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"compromiseDate\":\"pas une date\"}"))
                .andExpect(status().isBadRequest());
        // Lecture seule, puis module coupé.
        agencyStates.readOnly(ORG);
        mockMvc.perform(as(post(base + "/draft/document"), ORG, "PRO"))
                .andExpect(status().isPaymentRequired());
        agencyStates.active(ORG);
        agencyStates.moduleOff(ORG, com.example.backend.entitlement.Feature.MODULE_CLOSING);
        mockMvc.perform(
                        as(post(base + "/init"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json))
                .andExpect(status().isForbidden());
        agencyStates.moduleOn(ORG, com.example.backend.entitlement.Feature.MODULE_CLOSING);
        assertThat(conditions.findAll().stream().filter(c -> d.getId().equals(c.getDossierId())))
                .isEmpty();

        // Avec crédit : la condition d'obtention du prêt fait partie de la liste.
        mockMvc.perform(
                        as(post(base + "/init"), ORG, "PRO")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conditions.length()").value(7));
        // Le brouillon s'enregistre deux fois : deux documents distincts, aucun écrasé.
        mockMvc.perform(as(post(base + "/draft/document"), ORG, "PRO")).andExpect(status().isOk());
        mockMvc.perform(as(post(base + "/draft/document"), ORG, "PRO")).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/documents/dossier/" + d.getId()), ORG, "PRO"))
                .andExpect(jsonPath("$.content.length()").value(2));
    }
}
