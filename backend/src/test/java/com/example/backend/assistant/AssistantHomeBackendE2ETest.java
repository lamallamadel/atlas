package com.example.backend.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.assistant.AssistantBrainClient.Message;
import com.example.backend.assistant.AssistantBrainClient.Tool;
import com.example.backend.assistant.AssistantBrainClient.ToolCall;
import com.example.backend.assistant.AssistantBrainClient.TurnRequest;
import com.example.backend.assistant.AssistantBrainClient.TurnResponse;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Assistant Atlas IA, étape 3 : compétences activées par l'administrateur pour l'agence, « À
 * traiter aujourd'hui » tiré des données de l'utilisateur, outils {@code mes_relances} et {@code
 * biens_pour_client}.
 */
@BackendE2ETest
class AssistantHomeBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-HOME-A";
    private static final String B = "ORG-HOME-B";
    private static final String SKILLS = "/api/v1/assistant/skills";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager em;

    private final List<TurnRequest> seen = new ArrayList<>();
    private Dossier late;
    private Dossier fresh;
    private Dossier colleagues;
    private Dossier ofB;

    @BeforeEach
    void seed() {
        agencies.aiOn(A);
        agencies.aiOn(B);
        late =
                data.dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Karim Idrissi")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        fresh = data.dossierBuilder().withOrgId(A).withLeadName("Youssef Tazi").persist();
        colleagues =
                data.dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Client de Omar")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        ofB =
                data.dossierBuilder()
                        .withOrgId(B)
                        .withLeadName("Client de B")
                        .withStatus(DossierStatus.QUALIFYING)
                        .persist();
        em.flush();
        LocalDateTime old = LocalDateTime.now().minusDays(6);
        jdbc.update(
                "UPDATE dossier SET assigned_to = 'nadia', created_at = ? WHERE id = ?",
                old,
                late.getId());
        jdbc.update("UPDATE dossier SET assigned_to = NULL WHERE id = ?", fresh.getId());
        jdbc.update(
                "UPDATE dossier SET assigned_to = 'omar', created_at = ? WHERE id = ?",
                old,
                colleagues.getId());
        jdbc.update(
                "UPDATE dossier SET assigned_to = 'nadia', created_at = ? WHERE id = ?",
                old,
                ofB.getId());
        jdbc.update(
                "DELETE FROM activity WHERE dossier_id IN (?, ?, ?, ?)",
                late.getId(),
                fresh.getId(),
                colleagues.getId(),
                ofB.getId());
        em.clear();
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode read(MockHttpServletRequestBuilder b) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(b)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private void model(String answer, ToolCall... calls) {
        List<TurnResponse> script = new ArrayList<>();
        if (calls.length > 0) {
            script.add(new TurnResponse(null, List.of(calls), "test"));
        }
        script.add(new TurnResponse(answer, List.of(), "test"));
        org.mockito.Mockito.doAnswer(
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

    private String lastToolResult() {
        List<Message> msgs = seen.get(seen.size() - 1).messages();
        return msgs.get(msgs.size() - 1).content();
    }

    @Test
    void skillsAreAllOnByDefault_agencyFiguresOnlyForManagers() throws Exception {
        JsonNode agent = read(as(get(SKILLS), A, "nadia", "AGENT"));
        assertThat(agent.size()).isEqualTo(6);
        assertThat(agent.findValuesAsText("code")).doesNotContain("SEMAINE_EN_CHIFFRES");
        assertThat(agent.findValues("enabled")).allMatch(JsonNode::asBoolean);

        JsonNode manager = read(as(get(SKILLS), A, "sara", "MANAGER"));
        assertThat(manager.size()).isEqualTo(7);
        assertThat(manager.get(0).get("prompt").asText()).isNotBlank();
    }

    @Test
    void onlyTheAdminSwitchesASkill_andAnOffSkillTakesItsToolAway() throws Exception {
        send(as(put(SKILLS + "/BIENS_POUR_CLIENT"), A, "nadia", "AGENT"), Map.of("enabled", false))
                .andExpect(status().isForbidden());
        send(as(put(SKILLS + "/BIENS_POUR_CLIENT"), A, "sara", "MANAGER"), Map.of("enabled", false))
                .andExpect(status().isForbidden());
        send(as(put(SKILLS + "/INVENTEE"), A, "admin", "ADMIN"), Map.of("enabled", false))
                .andExpect(status().isNotFound());
        send(as(put(SKILLS + "/BIENS_POUR_CLIENT"), A, "admin", "ADMIN"), Map.of("enabled", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        send(as(put(SKILLS + "/REDIGER_MESSAGE"), A, "admin", "ADMIN"), Map.of("enabled", false))
                .andExpect(status().isOk());

        JsonNode skills = read(as(get(SKILLS), A, "nadia", "AGENT"));
        for (JsonNode s : skills) {
            boolean off =
                    List.of("BIENS_POUR_CLIENT", "REDIGER_MESSAGE")
                            .contains(s.get("code").asText());
            assertThat(s.get("enabled").asBoolean()).as(s.get("code").asText()).isEqualTo(!off);
        }
        // L'autre agence garde ses compétences.
        assertThat(read(as(get(SKILLS), B, "nadia", "AGENT")).findValues("enabled"))
                .allMatch(JsonNode::asBoolean);

        model(
                "Compétence coupée.",
                new ToolCall("c1", "biens_pour_client", Map.of("dossier_id", late.getId())));
        send(
                        as(post("/api/v1/assistant/messages"), A, "nadia", "AGENT"),
                        Map.of("text", "Des biens ?"))
                .andExpect(status().isOk());
        assertThat(seen.get(0).tools())
                .extracting(Tool::name)
                .doesNotContain("biens_pour_client", "proposer_whatsapp")
                .contains("chercher_dossiers", "mes_relances", "proposer_tache");
        assertThat(lastToolResult()).contains("Outil non disponible");
    }

    @Test
    void todayIsDrawnFromTheUsersOwnData() throws Exception {
        LocalDateTime tenToday = LocalDate.now().atTime(10, 0);
        data.appointmentBuilder()
                .withOrgId(A)
                .withDossier(late)
                .withTimeRange(tenToday, tenToday.plusHours(1))
                .withLocation("Malabata")
                .withAssignedTo("nadia")
                .persist();
        data.appointmentBuilder()
                .withOrgId(A)
                .withDossier(colleagues)
                .withTimeRange(tenToday, tenToday.plusHours(1))
                .withAssignedTo("omar")
                .persist();
        jdbc.update(
                "INSERT INTO task (org_id, dossier_id, assigned_to, title, due_date, priority, status,"
                        + " created_at, updated_at) VALUES (?, ?, 'nadia', 'Envoyer le mandat', ?, 'MEDIUM',"
                        + " 'TODO', ?, ?)",
                A,
                late.getId(),
                LocalDateTime.now().minusDays(1),
                LocalDateTime.now(),
                LocalDateTime.now());
        em.flush();
        em.clear();

        JsonNode cards = read(as(get("/api/v1/assistant/today"), A, "nadia", "AGENT"));
        assertThat(cards.findValuesAsText("kind"))
                .containsExactly("RELANCES", "VISITES", "NOUVEAUX", "TACHES");
        String all = cards.toString();
        assertThat(all)
                .contains(
                        "1 relance en retard",
                        "Karim Idrissi",
                        "10h00 avec Karim Idrissi, Malabata",
                        "Youssef Tazi",
                        "Envoyer le mandat")
                .doesNotContain("Client de Omar", "Client de B");
        assertThat(cards.get(0).get("prompt").asText())
                .isEqualTo(AssistantSkill.MES_RELANCES.prompt());

        // Un collègue sans rien à faire n'a pas de carte vide ; il voit les nouveaux à attribuer.
        JsonNode omar = read(as(get("/api/v1/assistant/today"), A, "omar", "AGENT"));
        assertThat(omar.findValuesAsText("kind"))
                .containsExactly("RELANCES", "VISITES", "NOUVEAUX");
        assertThat(omar.toString()).contains("Client de Omar").doesNotContain("Karim Idrissi");
    }

    @Test
    void followUpsToolListsOnlyTheUsersLateDossiers() throws Exception {
        model("Voici vos relances.", new ToolCall("c1", "mes_relances", Map.of()));
        send(
                        as(post("/api/v1/assistant/messages"), A, "nadia", "AGENT"),
                        Map.of("text", "Mes relances ?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer.consulted[0]").value("vos relances"));
        assertThat(lastToolResult())
                .contains("[client 1]", "/pro/dossiers/" + late.getId())
                .doesNotContain("Karim Idrissi", "Client de Omar", "Client de B", "Youssef Tazi");
    }

    @Test
    void matchesForAForeignDossierAreRefused() throws Exception {
        model(
                "Introuvable.",
                new ToolCall("c1", "biens_pour_client", Map.of("dossier_id", ofB.getId())));
        send(as(post("/api/v1/assistant/messages"), A, "nadia", "AGENT"), Map.of("text", "Biens ?"))
                .andExpect(status().isOk());
        assertThat(lastToolResult()).contains("erreur").doesNotContain("Client de B");
    }

    @Test
    void usageCountsTheAgencysMessagesOfTheMonth_limitFollowsTheGrid() throws Exception {
        // An agency without a subscription row is not billed here: Réseau, 30 users, 3 000
        // requests each (PlanLimits).
        model("Bonjour.");
        send(as(post("/api/v1/assistant/messages"), A, "nadia", "AGENT"), Map.of("text", "Bonjour"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/assistant/usage"), A, "omar", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.used").value(1))
                .andExpect(jsonPath("$.limit").value(90_000));
        mockMvc.perform(as(get("/api/v1/assistant/usage"), B, "omar", "AGENT"))
                .andExpect(jsonPath("$.used").value(0));
    }
}
