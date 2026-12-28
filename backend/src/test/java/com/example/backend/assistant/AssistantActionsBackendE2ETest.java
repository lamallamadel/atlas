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
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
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
 * Assistant Atlas IA, étape 2 : le modèle (simulé) ne fait que proposer des cartes ; rien n'est
 * écrit avant le clic « Confirmer » de l'auteur, qui passe par le service de l'écran.
 */
@BackendE2ETest
class AssistantActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ACT-A";
    private static final String B = "ORG-ACT-B";
    private static final String MESSAGES = "/api/v1/assistant/messages";
    private static final String ACTIONS = "/api/v1/assistant/actions/";
    private static final String PHONE = "+212600112233";

    @MockitoBean private AssistantBrainClient brain;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager em;

    private final List<TurnRequest> seen = new ArrayList<>();
    private Dossier alami;
    private Dossier ofB;

    @BeforeEach
    void seed() {
        agencies.aiOn(A);
        agencies.aiOn(B);
        alami =
                data.dossierBuilder()
                        .withOrgId(A)
                        .withLeadName("Ahmed Alami")
                        .withLeadPhone(PHONE)
                        .persist();
        ofB = data.dossierBuilder().withOrgId(B).withLeadName("Client de B").persist();
        em.flush();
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

    private static ToolCall call(String name, Map<String, Object> input) {
        return new ToolCall("c-" + name + input.hashCode(), name, input);
    }

    private String lastToolResult() {
        List<Message> msgs = seen.get(seen.size() - 1).messages();
        return msgs.get(msgs.size() - 1).content();
    }

    /** Pose la question et renvoie la réponse JSON. */
    private JsonNode ask(String org, String sub, String text) throws Exception {
        String body =
                send(as(post(MESSAGES), org, sub, "AGENT"), Map.of("text", text))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body);
    }

    private long tasksTitled(String title) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM task WHERE org_id = ? AND title = ?", Long.class, A, title);
    }

    private ResultActions confirm(long id, String org, String sub, Object body) throws Exception {
        return send(as(post(ACTIONS + id + "/confirm"), org, sub, "AGENT"), body);
    }

    private static String tomorrowAt(int hour) {
        return LocalDate.now().plusDays(1) + String.format(" %02d:00", hour);
    }

    @Test
    void aProposedTaskIsWrittenOnlyAfterTheAuthorConfirmsIt() throws Exception {
        model(
                "Une carte attend votre confirmation.",
                call(
                        "proposer_tache",
                        Map.of(
                                "titre", "Rappeler Ahmed",
                                "echeance", tomorrowAt(10),
                                "dossier_id", alami.getId())));

        JsonNode reply = ask(A, "nadia", "Rappelle-moi d'appeler Ahmed demain à 10 h");
        JsonNode card = reply.at("/answer/actions/0");
        assertThat(card.get("status").asText()).isEqualTo("PROPOSEE");
        assertThat(card.get("summary").asText()).startsWith("Créer une tâche pour le");
        assertThat(card.get("editable").asBoolean()).isTrue();
        assertThat(lastToolResult()).contains("Rien n'est fait").doesNotContain("erreur");
        assertThat(seen.get(0).tools()).extracting(Tool::name).contains("proposer_tache");
        assertThat(tasksTitled("Rappeler Ahmed")).isZero();

        long id = card.get("id").asLong();
        confirm(id, A, "nadia", Map.of("text", "Rappeler Ahmed Alami"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAITE"))
                .andExpect(jsonPath("$.outcome").value("Tâche créée."));
        assertThat(tasksTitled("Rappeler Ahmed Alami")).isOne();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT assigned_to FROM task WHERE org_id = ? AND title = ?",
                                String.class,
                                A,
                                "Rappeler Ahmed Alami"))
                .isEqualTo("nadia");

        confirm(id, A, "nadia", Map.of()).andExpect(status().isConflict());
        assertThat(tasksTitled("Rappeler Ahmed Alami")).isOne();

        // La carte revient avec la conversation, faite.
        String conv = reply.at("/conversation/id").asText();
        mockMvc.perform(as(get("/api/v1/assistant/conversations/" + conv), A, "nadia", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[1].actions[0].status").value("FAITE"));
    }

    @Test
    void aCancelledCardDoesNothingAndCannotBeConfirmedAfterwards() throws Exception {
        model("Carte prête.", call("proposer_tache", Map.of("titre", "Préparer le compromis")));
        long id = ask(A, "nadia", "Ajoute une tâche").at("/answer/actions/0/id").asLong();

        send(as(post(ACTIONS + id + "/cancel"), A, "nadia", "AGENT"), Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANNULEE"));
        confirm(id, A, "nadia", Map.of()).andExpect(status().isConflict());
        assertThat(tasksTitled("Préparer le compromis")).isZero();
    }

    @Test
    void onlyTheAuthorCanConfirm_aColleagueOrAnotherAgencyGets404() throws Exception {
        model("Carte prête.", call("proposer_tache", Map.of("titre", "Tâche de Nadia")));
        long id = ask(A, "nadia", "Ajoute une tâche").at("/answer/actions/0/id").asLong();

        confirm(id, A, "karim", Map.of()).andExpect(status().isNotFound());
        confirm(id, B, "nadia", Map.of()).andExpect(status().isNotFound());
        send(as(post(ACTIONS + id + "/cancel"), A, "karim", "AGENT"), Map.of())
                .andExpect(status().isNotFound());
        assertThat(tasksTitled("Tâche de Nadia")).isZero();
    }

    @Test
    void aDossierOfAnotherAgencyCannotBeTheTargetOfACard() throws Exception {
        model(
                "Je ne trouve pas ce dossier.",
                call("proposer_tache", Map.of("titre", "Espionner", "dossier_id", ofB.getId())));
        JsonNode reply = ask(A, "nadia", "Tâche sur le dossier de B");
        assertThat(reply.at("/answer/actions").size()).isZero();
        assertThat(lastToolResult()).contains("erreur").doesNotContain("Client de B");
    }

    @Test
    void aStatusChangeMustBeAnAllowedMoveAndIsAppliedOnConfirm() throws Exception {
        String body =
                mockMvc.perform(
                                as(
                                        get("/api/v1/dossiers/" + alami.getId() + "/transitions"),
                                        A,
                                        "nadia",
                                        "AGENT"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String startCode =
                jdbc.queryForObject(
                        "SELECT status_code FROM dossier WHERE id = ?",
                        String.class,
                        alami.getId());
        String startStatus =
                jdbc.queryForObject(
                        "SELECT status FROM dossier WHERE id = ?", String.class, alami.getId());
        JsonNode move = null;
        for (JsonNode o : objectMapper.readTree(body).get("transitions")) {
            if (o.get("requires").isEmpty() && !o.get("needsApproval").asBoolean()) {
                move = o;
                break;
            }
        }
        assertThat(move).as("un passage simple depuis le statut de départ").isNotNull();
        String code = move.get("statusCode").asText();

        model(
                "Statut impossible.",
                call(
                        "proposer_statut",
                        Map.of("dossier_id", alami.getId(), "statut_code", "INVENTE")));
        assertThat(ask(A, "nadia", "Passe-le en inventé").at("/answer/actions").size()).isZero();
        assertThat(lastToolResult()).contains("n'est pas permis");

        // « Gagné » demande un prix et une date : l'assistant renvoie à la page du dossier.
        jdbc.update(
                "UPDATE dossier SET status_code = 'CRM_VISIT_PLANNED', status = 'APPOINTMENT'"
                        + " WHERE id = ?",
                alami.getId());
        em.flush();
        em.clear();
        seen.clear();
        model(
                "Conclusion à faire à l'écran.",
                call(
                        "proposer_statut",
                        Map.of("dossier_id", alami.getId(), "statut_code", "CRM_CLOSED_WON")));
        assertThat(ask(A, "nadia", "Passe-le en gagné").at("/answer/actions").size()).isZero();
        assertThat(lastToolResult()).contains("prix final");
        jdbc.update(
                "UPDATE dossier SET status_code = ?, status = ? WHERE id = ?",
                startCode,
                startStatus,
                alami.getId());
        em.flush();
        em.clear();

        seen.clear();
        model(
                "Carte prête.",
                call("proposer_statut", Map.of("dossier_id", alami.getId(), "statut_code", code)));
        long id = ask(A, "nadia", "Avance le dossier").at("/answer/actions/0/id").asLong();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status_code FROM dossier WHERE id = ?",
                                String.class,
                                alami.getId()))
                .isNotEqualTo(code);

        confirm(id, A, "nadia", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAITE"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status_code FROM dossier WHERE id = ?",
                                String.class,
                                alami.getId()))
                .isEqualTo(code);
    }

    @Test
    void anAppointmentIsPlannedOnConfirm_aPastTimeIsRefused() throws Exception {
        model(
                "Impossible.",
                call(
                        "proposer_rendez_vous",
                        Map.of("dossier_id", alami.getId(), "debut", "2020-01-01 10:00")));
        assertThat(ask(A, "nadia", "Visite hier").at("/answer/actions").size()).isZero();
        assertThat(lastToolResult()).contains("déjà passé");

        seen.clear();
        model(
                "Carte prête.",
                call(
                        "proposer_rendez_vous",
                        Map.of(
                                "dossier_id",
                                alami.getId(),
                                "debut",
                                OpenSlot.in(1, 15).toString().replace('T', ' '),
                                "duree_minutes",
                                45,
                                "lieu",
                                "Agence")));
        JsonNode card = ask(A, "nadia", "Visite demain 15 h").at("/answer/actions/0");
        assertThat(card.get("summary").asText()).contains("Ahmed Alami").contains("45 min");
        long before = appointments();

        confirm(card.get("id").asLong(), A, "nadia", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAITE"))
                .andExpect(
                        jsonPath("$.link")
                                .value("/pro/dossiers/" + alami.getId() + "?onglet=rendezvous"));
        assertThat(appointments()).isEqualTo(before + 1);
    }

    private long appointments() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM appointment WHERE dossier_id = ?", Long.class, alami.getId());
    }

    @Test
    void aWhatsAppNeedsAnOpenWindowAndLeavesThroughTheUsualQueue() throws Exception {
        model(
                "Fenêtre fermée.",
                call(
                        "proposer_whatsapp",
                        Map.of("dossier_id", alami.getId(), "texte", "Bonjour Ahmed")));
        assertThat(ask(A, "nadia", "Écris à Ahmed").at("/answer/actions").size()).isZero();
        assertThat(lastToolResult()).contains("24 h");

        LocalDateTime now = LocalDateTime.now();
        jdbc.update(
                "INSERT INTO whatsapp_session_window (org_id, phone_number, window_opens_at,"
                        + " window_expires_at, last_inbound_message_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                A,
                PHONE,
                now.minusHours(3),
                now.plusHours(23),
                now.minusHours(3),
                now,
                now);
        seen.clear();
        model(
                "Carte prête.",
                call(
                        "proposer_whatsapp",
                        Map.of("dossier_id", alami.getId(), "texte", "Bonjour Ahmed")));
        JsonNode card = ask(A, "nadia", "Écris à Ahmed").at("/answer/actions/0");
        assertThat(card.get("text").asText()).isEqualTo("Bonjour Ahmed");
        assertThat(outbound()).isZero();

        confirm(card.get("id").asLong(), A, "nadia", Map.of("text", "Bonjour M. Alami"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAITE"));
        assertThat(outbound()).isOne();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT content FROM message WHERE dossier_id = ? ORDER BY id DESC"
                                        + " LIMIT 1",
                                String.class,
                                alami.getId()))
                .isEqualTo("Bonjour M. Alami");
    }

    private long outbound() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbound_message WHERE dossier_id = ?",
                Long.class,
                alami.getId());
    }

    @Test
    void aRefusalOnConfirmKeepsTheCardWithItsReason() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        jdbc.update(
                "INSERT INTO whatsapp_session_window (org_id, phone_number, window_opens_at,"
                        + " window_expires_at, last_inbound_message_at, created_at, updated_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                A,
                PHONE,
                now.minusHours(3),
                now.plusHours(23),
                now.minusHours(3),
                now,
                now);
        model(
                "Carte prête.",
                call(
                        "proposer_whatsapp",
                        Map.of("dossier_id", alami.getId(), "texte", "Bonjour Ahmed")));
        long id = ask(A, "nadia", "Écris à Ahmed").at("/answer/actions/0/id").asLong();

        // Le client n'a plus écrit depuis 24 h au moment du clic.
        jdbc.update(
                "UPDATE whatsapp_session_window SET window_expires_at = ? WHERE org_id = ?",
                now.minusHours(3),
                A);
        em.clear();
        confirm(id, A, "nadia", Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROPOSEE"))
                .andExpect(
                        jsonPath("$.outcome").value(org.hamcrest.Matchers.containsString("24 h")));
        assertThat(outbound()).isZero();
    }

    @Test
    void aReadOnlyAgencyCanStillAskButNotConfirm() throws Exception {
        model("Carte prête.", call("proposer_tache", Map.of("titre", "Tâche en lecture seule")));
        long id = ask(A, "nadia", "Ajoute une tâche").at("/answer/actions/0/id").asLong();

        agencies.readOnly(A);
        confirm(id, A, "nadia", Map.of()).andExpect(status().isPaymentRequired());
        assertThat(tasksTitled("Tâche en lecture seule")).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM assistant_action WHERE id = ?",
                                String.class,
                                id))
                .isEqualTo("PROPOSEE");
    }

    @Test
    void atMostThreeCardsPerAnswer() throws Exception {
        model(
                "Cartes prêtes.",
                call("proposer_tache", Map.of("titre", "T1")),
                call("proposer_tache", Map.of("titre", "T2")),
                call("proposer_tache", Map.of("titre", "T3")),
                call("proposer_tache", Map.of("titre", "T4")));
        JsonNode reply = ask(A, "nadia", "Quatre tâches");
        assertThat(reply.at("/answer/actions").size()).isEqualTo(3);
        assertThat(lastToolResult()).contains("Trois cartes au plus");
    }

    @Test
    void deletingTheConversationDeletesItsCards() throws Exception {
        model("Carte prête.", call("proposer_tache", Map.of("titre", "Éphémère")));
        String conv = ask(A, "nadia", "Ajoute une tâche").at("/conversation/id").asText();
        mockMvc.perform(as(delete("/api/v1/assistant/conversations/" + conv), A, "nadia", "AGENT"))
                .andExpect(status().isNoContent());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM assistant_action WHERE org_id = ?",
                                Integer.class,
                                A))
                .isZero();
    }

    @Test
    void mentionedDossiersAreGivenToTheModelOnlyWhenReadable() throws Exception {
        model("Bien noté.");
        send(
                        as(post(MESSAGES), A, "nadia", "AGENT"),
                        Map.of(
                                "text",
                                "Compare @Ahmed et @B",
                                "mentions",
                                List.of(
                                        Map.of("type", "dossier", "id", alami.getId()),
                                        Map.of("type", "dossier", "id", ofB.getId()))))
                .andExpect(status().isOk());
        assertThat(seen.get(0).context())
                .contains("Cité par l'utilisateur : le dossier " + alami.getId())
                .doesNotContain("Client de B");
    }
}
