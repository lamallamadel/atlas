package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Éditeur graphique des règles : positions des statuts enregistrées dans le brouillon, actions
 * automatiques d'un passage (tâche, e-mail au client) validées à l'enregistrement et exécutées
 * après le changement de statut, et « Tester les règles » (simulation avec rôle, champs remplis,
 * raisons en français). Les effets se lisent après validation réelle de la requête : les tests
 * correspondants ne tournent pas dans une transaction, et l'agence de test est effacée après.
 */
@BackendE2ETest
class WorkflowGraphEditorBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "T-WF-GRAPH";
    private static final String BASE = "/api/v1/workflow/definitions";

    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void deleteTheTestAgency() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException fkStillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String role) {
        return b.header(TENANT_HEADER, ORG).with(asUser(ORG, role.toLowerCase() + "-graph", role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(JsonNode node) {
        return objectMapper.convertValue(node, Map.class);
    }

    private Map<String, Object> draft() throws Exception {
        return asMap(
                json(
                        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), "ADMIN"))
                                .andExpect(status().isCreated())));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> move(Map<String, Object> def, String from, String to) {
        return ((List<Map<String, Object>>) def.get("transitionsJson"))
                .stream()
                        .filter(t -> from.equals(t.get("fromState")) && to.equals(t.get("toState")))
                        .findFirst()
                        .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> state(Map<String, Object> def, String code) {
        return ((List<Map<String, Object>>) def.get("statesJson"))
                .stream().filter(s -> code.equals(s.get("stateCode"))).findFirst().orElseThrow();
    }

    private long dossier(String email) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("leadName", "Samira Bennani");
        body.put("leadPhone", "+212600002222");
        body.put("caseType", "CRM_LEAD_BUY");
        if (email != null) {
            body.put(
                    "initialParty",
                    Map.of("role", "BUYER", "name", "Samira Bennani", "email", email));
        }
        return json(send(as(post("/api/v1/dossiers"), "ADMIN"), body)
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private void moveDossier(long id, String code) throws Exception {
        send(as(patch("/api/v1/dossiers/" + id + "/status"), "AGENT"), Map.of("statusCode", code))
                .andExpect(status().isOk());
    }

    @Test
    void positionsAndActionsAreKeptInTheDraft_badActionsAreRefused() throws Exception {
        Map<String, Object> def = draft();
        long id = ((Number) def.get("id")).longValue();
        state(def, "CRM_NEW").put("positionX", 40);
        state(def, "CRM_NEW").put("positionY", 120);
        move(def, "CRM_NEW", "CRM_QUALIFIED").put("label", "Qualifier");
        move(def, "CRM_NEW", "CRM_QUALIFIED")
                .put(
                        "actionsJson",
                        List.of(
                                Map.of(
                                        "type",
                                        "CREATE_TASK",
                                        "title",
                                        "Appeler pour la visite",
                                        "dueInDays",
                                        2)));
        JsonNode saved =
                json(send(as(put(BASE + "/" + id), "ADMIN"), def).andExpect(status().isOk()));
        Map<String, Object> back = asMap(saved);
        assertThat(state(back, "CRM_NEW"))
                .containsEntry("positionX", 40)
                .containsEntry("positionY", 120);
        assertThat(move(back, "CRM_NEW", "CRM_QUALIFIED"))
                .containsEntry("label", "Qualifier")
                .containsKey("actionsJson");

        // Action inconnue, tâche sans titre, échéance hors limites, e-mail sans texte : 400, rien
        // d'écrit.
        for (Map<String, Object> bad :
                List.<Map<String, Object>>of(
                        Map.of("type", "DELETE_EVERYTHING"),
                        Map.of("type", "CREATE_TASK", "title", " "),
                        Map.of("type", "CREATE_TASK", "title", "Relance", "dueInDays", 400),
                        Map.of("type", "SEND_EMAIL", "text", ""))) {
            move(def, "CRM_NEW", "CRM_QUALIFIED").put("actionsJson", List.of(bad));
            send(as(put(BASE + "/" + id), "ADMIN"), def)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").exists());
        }
        assertThat(asMap(json(mockMvc.perform(as(get(BASE + "/" + id), "ADMIN")))).toString())
                .contains("Appeler pour la visite");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void anActivePassageRunsItsActions_taskForTheAgent_emailOnlyWithConsent() throws Exception {
        Map<String, Object> def = draft();
        long id = ((Number) def.get("id")).longValue();
        List<Map<String, Object>> actions = new ArrayList<>();
        actions.add(
                Map.of(
                        "type",
                        "CREATE_TASK",
                        "title",
                        "Proposer des biens",
                        "dueInDays",
                        3,
                        "assignTo",
                        "DOSSIER_AGENT"));
        actions.add(
                Map.of(
                        "type",
                        "SEND_EMAIL",
                        "subject",
                        "Votre recherche",
                        "text",
                        "Bonjour {prenom}, votre recherche est qualifiée. {agence}"));
        move(def, "CRM_NEW", "CRM_QUALIFIED").put("actionsJson", actions);
        send(as(put(BASE + "/" + id), "ADMIN"), def).andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), "ADMIN")).andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/" + id + "/activate"), "ADMIN"))
                .andExpect(status().isOk());

        // Avec accord du client pour l'e-mail : tâche et e-mail.
        long withConsent = dossier("samira@exemple.ma");
        send(
                        as(post("/api/v1/consentements"), "ADMIN"),
                        Map.of(
                                "dossierId",
                                withConsent,
                                "channel",
                                "EMAIL",
                                "consentType",
                                "TRANSACTIONNEL",
                                "status",
                                "GRANTED"))
                .andExpect(status().isCreated());
        moveDossier(withConsent, "CRM_QUALIFIED");
        List<Map<String, Object>> tasks =
                jdbc.queryForList(
                        "SELECT title, due_date FROM task WHERE dossier_id = ?", withConsent);
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).get("title")).isEqualTo("Proposer des biens");
        assertThat(tasks.get(0).get("due_date")).isNotNull();
        List<Map<String, Object>> mails =
                jdbc.queryForList(
                        "SELECT channel, to_recipient, subject, payload_json FROM"
                                + " outbound_message WHERE dossier_id = ?",
                        withConsent);
        assertThat(mails).hasSize(1);
        assertThat(mails.get(0).get("channel")).isEqualTo("EMAIL");
        assertThat(mails.get(0).get("to_recipient")).isEqualTo("samira@exemple.ma");
        Object payload = mails.get(0).get("payload_json");
        assertThat(
                        payload instanceof byte[] bytes
                                ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8)
                                : String.valueOf(payload))
                .contains("Bonjour Samira, votre recherche est qualifiée.");

        // Sans accord : la tâche, pas d'e-mail ; le changement de statut passe quand même.
        long noConsent = dossier("autre@exemple.ma");
        moveDossier(noConsent, "CRM_QUALIFIED");
        assertThat(jdbc.queryForList("SELECT id FROM task WHERE dossier_id = ?", noConsent))
                .hasSize(1);
        assertThat(
                        jdbc.queryForList(
                                "SELECT id FROM outbound_message WHERE dossier_id = ?", noConsent))
                .isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status_code FROM dossier WHERE id = ?",
                                String.class,
                                noConsent))
                .isEqualTo("CRM_QUALIFIED");

        // Un autre passage, sans action : rien de plus.
        moveDossier(noConsent, "CRM_VISIT_PLANNED");
        assertThat(jdbc.queryForList("SELECT id FROM task WHERE dossier_id = ?", noConsent))
                .hasSize(1);
    }

    @Test
    void testingTheRules_saysWhichMovesPassAndWhy_inFrench() throws Exception {
        Map<String, Object> def = draft();
        long id = ((Number) def.get("id")).longValue();
        move(def, "CRM_NEW", "CRM_QUALIFIED").put("requiredFields", List.of("leadEmail"));
        move(def, "CRM_NEW", "CRM_VISIT_PLANNED")
                .put("allowedRoles", List.of("MANAGER", "ADMIN", "SUPER_ADMIN"));
        move(def, "CRM_NEW", "CRM_QUALIFYING")
                .put(
                        "actionsJson",
                        List.of(
                                Map.of(
                                        "type",
                                        "CREATE_TASK",
                                        "title",
                                        "Rappeler",
                                        "dueInDays",
                                        1)));
        send(as(put(BASE + "/" + id), "ADMIN"), def).andExpect(status().isOk());

        JsonNode result =
                json(
                        send(
                                        as(post("/api/v1/workflow/simulations"), "ADMIN"),
                                        Map.of(
                                                "workflowDefinitionId",
                                                id,
                                                "simulationName",
                                                "Agent sans e-mail",
                                                "currentState",
                                                "CRM_NEW",
                                                "role",
                                                "AGENT",
                                                "testDataJson",
                                                Map.of("leadPhone", true)))
                                .andExpect(status().is2xxSuccessful()));
        Map<String, JsonNode> moves = new HashMap<>();
        result.get("resultJson").get("moves").forEach(m -> moves.put(m.get("toState").asText(), m));
        assertThat(moves.get("CRM_QUALIFYING").get("allowed").asBoolean()).isTrue();
        assertThat(moves.get("CRM_QUALIFYING").get("actions").get(0).asText())
                .isEqualTo("Tâche « Rappeler », à faire sous 1 jour");
        assertThat(moves.get("CRM_QUALIFIED").get("allowed").asBoolean()).isFalse();
        assertThat(moves.get("CRM_QUALIFIED").get("reasons").get(0).asText())
                .isEqualTo("Il manque : e-mail du client.");
        assertThat(moves.get("CRM_VISIT_PLANNED").get("allowed").asBoolean()).isFalse();
        assertThat(moves.get("CRM_VISIT_PLANNED").get("reasons").get(0).asText())
                .isEqualTo("Réservé aux managers et à l’administrateur.");
        assertThat(result.get("resultJson").get("possibleTransitions").toString())
                .contains("CRM_QUALIFYING")
                .doesNotContain("CRM_QUALIFIED\"");

        // Un manager avec l'e-mail : tout passe.
        JsonNode manager =
                json(
                        send(
                                        as(post("/api/v1/workflow/simulations"), "ADMIN"),
                                        Map.of(
                                                "workflowDefinitionId",
                                                id,
                                                "simulationName",
                                                "Manager",
                                                "currentState",
                                                "CRM_NEW",
                                                "role",
                                                "MANAGER",
                                                "testDataJson",
                                                Map.of("leadEmail", true)))
                                .andExpect(status().is2xxSuccessful()));
        manager.get("resultJson")
                .get("moves")
                .forEach(m -> assertThat(m.get("allowed").asBoolean()).isTrue());
    }
}
