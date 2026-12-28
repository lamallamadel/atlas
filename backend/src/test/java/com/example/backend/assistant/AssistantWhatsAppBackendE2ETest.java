package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.assistant.AssistantBrainClient.ToolCall;
import com.example.backend.assistant.AssistantBrainClient.TurnRequest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.dto.WhatsAppWebhookPayload;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.WhatsAppMessageProcessingService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Atlas IA sur WhatsApp (étape 5c). Les messages reçus sont traités après le commit, comme en vrai
 * : ici chaque requête est validée, puis les agences de test sont effacées.
 */
@BackendE2ETest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AssistantWhatsAppBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "WA-ASSIST-A";
    private static final String B = "WA-ASSIST-B";
    private static final String BASE = "/api/v1/assistant/whatsapp";
    private static final String NADIA_PHONE = "212612345678";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WhatsAppProviderConfigRepository configs;
    @Autowired private WhatsAppMessageProcessingService inbound;
    @Autowired private AssistantWhatsApp whatsApp;
    @Autowired private AssistantSchedules schedules;

    private final List<TurnRequest> seen = new ArrayList<>();
    private int messageSeq;

    @BeforeEach
    void setUp() {
        agencies.aiOn(A);
        agencies.aiOn(B);
        whatsApp.runInline();
    }

    @AfterEach
    void deleteTheTestAgencies() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            for (String table : tables) {
                for (String org : List.of(A, B)) {
                    try {
                        jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", org);
                    } catch (DataAccessException fkStillReferenced) {
                        // une autre passe
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ outils

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private void agencyWhatsApp(String org) {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(org);
        c.setPhoneNumberId("pn-" + org);
        c.setDisplayPhoneNumber("+212 5 22 00 00 00");
        c.setApiKeyEncrypted("k");
        c.setApiSecretEncrypted("s");
        c.setWebhookSecretEncrypted("w");
        c.setEnabled(true);
        c.setCreatedAt(LocalDateTime.now());
        c.setUpdatedAt(LocalDateTime.now());
        configs.save(c);
    }

    /** Le code affiché à l'agent, puis son envoi depuis le téléphone. */
    private void link(String org, String sub, String role, String phone) throws Exception {
        String code =
                objectMapper
                        .readTree(
                                mockMvc.perform(as(post(BASE + "/link"), org, sub, role))
                                        .andExpect(status().isOk())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("code")
                        .asText();
        receive(org, phone, "ATLAS " + code);
    }

    private String receive(String org, String from, String text) throws Exception {
        String id = "wamid.atlas-ia-" + System.nanoTime() + "-" + (messageSeq++);
        receiveWithId(org, from, text, id);
        return id;
    }

    private void receiveWithId(String org, String from, String text, String id) throws Exception {
        String json =
                """
                {"object":"whatsapp_business_account","entry":[{"id":"1","changes":[{"field":"messages",
                 "value":{"messaging_product":"whatsapp","contacts":[{"profile":{"name":"Nadia"},"wa_id":"%s"}],
                 "messages":[{"from":"%s","id":"%s","timestamp":"%d","type":"text","text":{"body":%s}}]}}]}]}
                """
                        .formatted(
                                from,
                                from,
                                id,
                                System.currentTimeMillis() / 1000,
                                objectMapper.writeValueAsString(text));
        inbound.processInboundMessage(
                objectMapper.readValue(json, WhatsAppWebhookPayload.class), org);
    }

    private List<Map<String, Object>> sentTo(String org, String phone) {
        return jdbc.queryForList(
                "SELECT id, template_code, payload_json FROM outbound_message WHERE org_id = ? AND"
                        + " to_recipient = ? ORDER BY id",
                org,
                phone);
    }

    private static String body(Map<String, Object> row) {
        Object v = row.get("payload_json");
        return v instanceof byte[] b
                ? new String(b, java.nio.charset.StandardCharsets.UTF_8)
                : String.valueOf(v);
    }

    private void model(String answer, ToolCall... calls) {
        List<TurnResponse> script = new ArrayList<>();
        if (calls.length > 0) {
            script.add(new TurnResponse(null, List.of(calls), "test"));
        }
        script.add(new TurnResponse(answer, List.of(), "test"));
        doAnswer(
                        inv -> {
                            TurnRequest r = inv.getArgument(0);
                            seen.add(
                                    new TurnRequest(
                                            List.copyOf(r.messages()), r.tools(), r.context()));
                            return Optional.of(script.remove(0));
                        })
                .when(brain)
                .turn(any());
    }

    private int dossiersWithPhone(String org, String phone) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM lead WHERE org_id = ? AND phone LIKE ?",
                Integer.class,
                org,
                "%" + phone.substring(phone.length() - 9));
    }

    // ------------------------------------------------------------------ tests

    @Test
    void theNumberIsLinkedOnlyByTheCodeSentFromThePhone_andOpensNoDossier() throws Exception {
        mockMvc.perform(as(post(BASE + "/link"), A, "nadia", "AGENT"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("WHATSAPP_NOT_CONFIGURED"));
        agencyWhatsApp(A);
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.agencyReady").value(true))
                .andExpect(jsonPath("$.linked").value(false))
                .andExpect(jsonPath("$.canPrepareTemplate").value(false));

        // Un mauvais code ne relie rien (le message suit le chemin habituel d'un client).
        mockMvc.perform(as(post(BASE + "/link"), A, "nadia", "AGENT")).andExpect(status().isOk());
        receive(A, "212699999999", "ATLAS 000000");
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.linked").value(false));

        link(A, "nadia", "AGENT", NADIA_PHONE);
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.linked").value(true))
                .andExpect(jsonPath("$.phone").value("+212 ••• •• 56 78"));
        assertThat(sentTo(A, "+" + NADIA_PHONE)).hasSize(1);
        assertThat(body(sentTo(A, "+" + NADIA_PHONE).get(0))).contains("relié à Atlas IA");
        assertThat(dossiersWithPhone(A, NADIA_PHONE)).isZero();

        // Le code a servi : renvoyé, il ne relie plus rien et n'est pas traité comme une question.
        mockMvc.perform(as(delete(BASE), A, "nadia", "AGENT")).andExpect(status().isNoContent());
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.linked").value(false));
    }

    @Test
    void aQuestionIsAnsweredWithTheMembersRights_andTheSameMessageOnlyOnce() throws Exception {
        agencyWhatsApp(A);
        Dossier own = data.dossierBuilder().withOrgId(A).withLeadName("Karim Idrissi").persist();
        Dossier other = data.dossierBuilder().withOrgId(A).withLeadName("Karim Bennani").persist();
        Dossier ofB = data.dossierBuilder().withOrgId(B).withLeadName("Karim de B").persist();
        jdbc.update("UPDATE dossier SET assigned_to = 'nadia' WHERE id = ?", own.getId());
        jdbc.update("UPDATE dossier SET assigned_to = 'omar' WHERE id = ?", other.getId());
        mockMvc.perform(
                        as(put("/api/v1/team/settings"), A, "admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());
        link(A, "nadia", "AGENT", NADIA_PHONE);

        model(
                "Le dossier de [Karim Idrissi](/pro/dossiers/" + own.getId() + ") est **nouveau**.",
                new ToolCall("c1", "chercher_dossiers", Map.of("texte", "Karim")));
        String id = receive(A, NADIA_PHONE, "Où en est Karim ?");

        String toolResult = seen.get(1).messages().getLast().content();
        assertThat(toolResult)
                .contains("/pro/dossiers/" + own.getId())
                .doesNotContain("Karim")
                .doesNotContain("Bennani")
                .doesNotContain("de B");
        List<Map<String, Object>> sent = sentTo(A, "+" + NADIA_PHONE);
        assertThat(body(sent.getLast()))
                .contains("Karim Idrissi (http://localhost:4200/pro/dossiers/" + own.getId() + ")")
                .contains("*nouveau*");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_conversation WHERE org_id = ? AND"
                                        + " user_id = 'nadia'",
                                Integer.class,
                                A))
                .isEqualTo(1);
        assertThat(dossiersWithPhone(A, NADIA_PHONE)).isZero();

        // Meta renvoie le même message : rien de plus.
        int before = sent.size();
        receiveWithId(A, NADIA_PHONE, "Où en est Karim ?", id);
        assertThat(sentTo(A, "+" + NADIA_PHONE)).hasSize(before);
        assertThat(seen).hasSize(2);

        // La question suivante continue la même conversation.
        model("Rien d'autre.");
        receive(A, NADIA_PHONE, "Et ensuite ?");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_conversation WHERE org_id = ? AND"
                                        + " user_id = 'nadia'",
                                Integer.class,
                                A))
                .isEqualTo(1);
    }

    @Test
    void aProposedCardIsConfirmedInAtlas_neverByWhatsApp() throws Exception {
        agencyWhatsApp(A);
        Dossier d = data.dossierBuilder().withOrgId(A).withLeadName("Sara Alaoui").persist();
        link(A, "nadia", "AGENT", NADIA_PHONE);
        String demain = LocalDate.now().plusDays(1) + " 09:00";
        model(
                "Voici la carte.",
                new ToolCall(
                        "p1",
                        "proposer_tache",
                        Map.of(
                                "dossier_id",
                                d.getId(),
                                "titre",
                                "Rappeler Sara",
                                "echeance",
                                demain)));
        receive(A, NADIA_PHONE, "Crée une tâche pour rappeler Sara demain");
        String last = body(sentTo(A, "+" + NADIA_PHONE).getLast());
        assertThat(last)
                .contains(
                        "Une carte attend votre confirmation dans Atlas :"
                                + " http://localhost:4200/pro/assistant?conversation=");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM task WHERE org_id = ?", Integer.class, A))
                .isZero();
    }

    @Test
    void aScheduledPageIsAnnouncedByTheApprovedTemplate_thenSentWholeWhenTheAgentReplies()
            throws Exception {
        agencyWhatsApp(A);
        // Sans numéro relié, pas de WhatsApp pour une tâche.
        mockMvc.perform(
                        as(put("/api/v1/assistant/schedules/BRIEF"), A, "nadia", "AGENT")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true,\"email\":false,\"whatsapp\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("WHATSAPP_NOT_LINKED"));
        link(A, "nadia", "AGENT", NADIA_PHONE);
        mockMvc.perform(
                        as(put("/api/v1/assistant/schedules/BRIEF"), A, "nadia", "AGENT")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true,\"email\":false,\"whatsapp\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.whatsapp").value(true));

        // L'administrateur prépare le modèle ; Meta l'approuve.
        mockMvc.perform(as(post(BASE + "/template"), A, "nadia", "AGENT"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(BASE + "/template"), A, "admin", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateStatus").value("DRAFT"));
        jdbc.update(
                "UPDATE whatsapp_template SET status = 'APPROVED' WHERE org_id = ? AND name = ?",
                A,
                AssistantWhatsApp.TEMPLATE);
        // Fenêtre de 24 h refermée.
        jdbc.update("DELETE FROM whatsapp_session_window WHERE org_id = ?", A);

        LocalDate monday =
                LocalDate.now(ZoneId.of("Africa/Casablanca"))
                        .with(TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        assertThat(
                        schedules.runDue(
                                monday.atTime(LocalTime.of(8, 5))
                                        .atZone(ZoneId.of("Africa/Casablanca"))))
                .isEqualTo(1);
        Map<String, Object> announce = sentTo(A, "+" + NADIA_PHONE).getLast();
        assertThat(announce.get("template_code")).isEqualTo(AssistantWhatsApp.TEMPLATE);
        assertThat(body(announce))
                .contains("votre brief du matin")
                .contains("/pro/assistant?conversation=");
        JsonNode payload = objectMapper.readTree(body(announce));
        if (payload.isTextual()) {
            payload = objectMapper.readTree(payload.asText());
        }
        assertThat(payload.at("/components/0/parameters"))
                .as("autant de variables que le modèle fourni")
                .hasSameSizeAs(
                        WhatsAppTemplateCatalog.versions(AssistantWhatsApp.TEMPLATE)
                                .get(0)
                                .examples());
        verify(brain, never()).turn(any());

        // « Oui » : la page entière part, sans appel au modèle.
        receive(A, NADIA_PHONE, "oui");
        Map<String, Object> page = sentTo(A, "+" + NADIA_PHONE).getLast();
        assertThat(page.get("template_code")).isNull();
        assertThat(body(page)).contains("*Brief du").contains("Journée calme");
        verify(brain, never()).turn(any());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_whatsapp_event WHERE org_id = ? AND"
                                        + " kind = 'PAGE_ENVOYEE'",
                                Integer.class,
                                A))
                .isEqualTo(1);
    }

    @Test
    void oneNumberServesOneMember_andAnotherAgencyNeverSeesTheLink() throws Exception {
        agencyWhatsApp(A);
        agencyWhatsApp(B);
        link(A, "nadia", "AGENT", NADIA_PHONE);
        link(A, "omar", "AGENT", NADIA_PHONE);
        mockMvc.perform(as(get(BASE), A, "nadia", "AGENT"))
                .andExpect(jsonPath("$.linked").value(false));
        mockMvc.perform(as(get(BASE), A, "omar", "AGENT"))
                .andExpect(jsonPath("$.linked").value(true));

        // Même numéro écrivant à l'agence B : un client comme un autre là-bas.
        model("ne doit pas être appelé");
        receive(B, NADIA_PHONE, "Bonjour, je cherche un appartement");
        verify(brain, never()).turn(any());
        assertThat(dossiersWithPhone(B, NADIA_PHONE)).isEqualTo(1);
        JsonNode bStatus =
                objectMapper.readTree(
                        mockMvc.perform(as(get(BASE), B, "omar", "AGENT"))
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(bStatus.get("linked").asBoolean()).isFalse();
    }

    @Test
    void insideThe24HourWindowThePageGoesWhole_withoutTheTemplate() throws Exception {
        agencyWhatsApp(A);
        link(A, "nadia", "AGENT", NADIA_PHONE);
        mockMvc.perform(
                        as(put("/api/v1/assistant/schedules/BRIEF"), A, "nadia", "AGENT")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true,\"email\":false,\"whatsapp\":true}"))
                .andExpect(status().isOk());
        LocalDate monday =
                LocalDate.now(ZoneId.of("Africa/Casablanca"))
                        .with(TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        assertThat(
                        schedules.runDue(
                                monday.atTime(LocalTime.of(8, 5))
                                        .atZone(ZoneId.of("Africa/Casablanca"))))
                .isEqualTo(1);
        Map<String, Object> page = sentTo(A, "+" + NADIA_PHONE).getLast();
        assertThat(page.get("template_code")).isNull();
        assertThat(body(page)).contains("*Brief du");
    }

    @Test
    void textForWhatsApp() {
        assertThat(whatsApp.forWhatsApp("Voir [Ali](/pro/dossiers/3), **urgent**\n- un\n- deux"))
                .isEqualTo(
                        "Voir Ali (http://localhost:4200/pro/dossiers/3), *urgent*\n• un\n• deux");
        assertThat(AssistantWhatsApp.oneLine("Ligne\n\nautre\t ligne", 300))
                .isEqualTo("Ligne autre ligne");
        assertThat(AssistantWhatsApp.variants("0612345678")).contains("+212612345678");
    }
}
