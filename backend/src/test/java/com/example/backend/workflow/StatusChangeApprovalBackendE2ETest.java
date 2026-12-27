package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Passage soumis à la validation d'un manager : l'agent qui le fait crée une demande (202), le
 * dossier ne bouge pas ; un manager valide (le passage s'applique en son nom) ou refuse ; le
 * demandeur est prévenu. Les managers et l'administrateur passent directement.
 */
@BackendE2ETest
class StatusChangeApprovalBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-APPRO-A";
    private static final String B = "ORG-APPRO-B";
    private static final String DEFS = "/api/v1/workflow/definitions";
    private static final String REQS = "/api/v1/status-change-requests";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role, String sub) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b, String role) {
        return as(b, A, role, role.toLowerCase() + "-appro");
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
    private void activateWithApprovalOnQualify(Object approvalValue) throws Exception {
        Map<String, Object> def =
                objectMapper.convertValue(
                        json(
                                mockMvc.perform(
                                                as(
                                                        post(DEFS + "/from-system/CRM_LEAD_BUY"),
                                                        "ADMIN"))
                                        .andExpect(status().isCreated())),
                        Map.class);
        long id = ((Number) def.get("id")).longValue();
        for (Map<String, Object> t : (List<Map<String, Object>>) def.get("transitionsJson")) {
            if ("CRM_NEW".equals(t.get("fromState")) && "CRM_QUALIFIED".equals(t.get("toState"))) {
                t.put("requiresApproval", approvalValue);
            }
        }
        send(as(put(DEFS + "/" + id), "ADMIN"), def).andExpect(status().isOk());
        mockMvc.perform(as(post(DEFS + "/" + id + "/publish"), "ADMIN")).andExpect(status().isOk());
        mockMvc.perform(as(post(DEFS + "/" + id + "/activate"), "ADMIN"))
                .andExpect(status().isOk());
    }

    private long dossier() throws Exception {
        return json(send(
                                as(post("/api/v1/dossiers"), "ADMIN"),
                                Map.of(
                                        "leadName",
                                        "Acheteur validé",
                                        "leadPhone",
                                        "+212600003333",
                                        "caseType",
                                        "CRM_LEAD_BUY"))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private String statusOf(long dossier) {
        entityManager.flush();
        return jdbc.queryForObject(
                "SELECT status_code FROM dossier WHERE id = ?", String.class, dossier);
    }

    private ResultActions move(long dossier, String role, String code) throws Exception {
        return send(
                as(patch("/api/v1/dossiers/" + dossier + "/status"), role),
                Map.of("statusCode", code));
    }

    @Test
    void anAgentAsks_aManagerApproves_theMoveAppliesInTheManagersName() throws Exception {
        activateWithApprovalOnQualify(true);
        long d = dossier();
        mockMvc.perform(as(get("/api/v1/dossiers/" + d + "/transitions"), "AGENT"))
                .andExpect(
                        jsonPath("$.transitions[?(@.statusCode == 'CRM_QUALIFIED')].needsApproval")
                                .value(true))
                .andExpect(
                        jsonPath("$.transitions[?(@.statusCode == 'CRM_QUALIFYING')].needsApproval")
                                .value(false));
        mockMvc.perform(as(get("/api/v1/dossiers/" + d + "/transitions"), "MANAGER"))
                .andExpect(
                        jsonPath("$.transitions[?(@.statusCode == 'CRM_QUALIFIED')].needsApproval")
                                .value(false));

        JsonNode req =
                json(
                        move(d, "AGENT", "CRM_QUALIFIED")
                                .andExpect(status().isAccepted())
                                .andExpect(jsonPath("$.status").value("PENDING"))
                                .andExpect(jsonPath("$.toCode").value("CRM_QUALIFIED"))
                                .andExpect(jsonPath("$.fromCode").value("CRM_NEW"))
                                .andExpect(jsonPath("$.requestedBy").value("agent-appro")));
        long id = req.get("id").asLong();
        assertThat(statusOf(d)).isEqualTo("CRM_NEW");
        // Une seule demande en attente par dossier.
        move(d, "AGENT", "CRM_QUALIFIED").andExpect(status().isConflict());
        // Les autres passages restent directs.
        assertThat(statusOf(d)).isEqualTo("CRM_NEW");

        // L'agent voit sa demande ; le manager voit les demandes en attente de l'agence.
        mockMvc.perform(as(get(REQS + "?dossierId=" + d), "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].toName").value("Qualifié"));
        mockMvc.perform(as(get(REQS + "?status=PENDING"), "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].dossierName").value("Acheteur validé"));

        // Ni un agent ni une autre agence ne valident.
        mockMvc.perform(as(post(REQS + "/" + id + "/approve"), "AGENT"))
                .andExpect(status().isForbidden());
        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(as(post(REQS + "/" + id + "/approve"), B, "MANAGER", "manager-b"))
                .andExpect(status().isNotFound());

        mockMvc.perform(as(post(REQS + "/" + id + "/approve"), "MANAGER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value("manager-appro"));
        assertThat(statusOf(d)).isEqualTo("CRM_QUALIFIED");
        entityManager.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT user_id FROM dossier_status_history WHERE dossier_id = ?"
                                        + " AND to_code = 'CRM_QUALIFIED'",
                                String.class,
                                d))
                .isEqualTo("manager-appro");
        assertThat(
                        jdbc.queryForList(
                                "SELECT subject FROM notification WHERE recipient = ? AND"
                                        + " dossier_id = ?",
                                String.class,
                                "agent-appro",
                                d))
                .anySatisfy(s -> assertThat(s).contains("validé"));
        // Déjà décidée : plus d'action.
        mockMvc.perform(as(post(REQS + "/" + id + "/reject"), "MANAGER"))
                .andExpect(status().isConflict());
    }

    @Test
    void aManagerMovesDirectly_aRejectionLeavesTheDossier_andTheRequesterIsTold() throws Exception {
        activateWithApprovalOnQualify(true);
        long direct = dossier();
        move(direct, "MANAGER", "CRM_QUALIFIED").andExpect(status().isOk());
        assertThat(statusOf(direct)).isEqualTo("CRM_QUALIFIED");

        long d = dossier();
        long id =
                json(move(d, "AGENT", "CRM_QUALIFIED").andExpect(status().isAccepted()))
                        .get("id")
                        .asLong();
        send(
                        as(post(REQS + "/" + id + "/reject"), "MANAGER"),
                        Map.of("note", "Appelez-le d'abord."))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionNote").value("Appelez-le d'abord."));
        assertThat(statusOf(d)).isEqualTo("CRM_NEW");
        assertThat(
                        jdbc.queryForList(
                                "SELECT message FROM notification WHERE recipient = ? AND"
                                        + " dossier_id = ?",
                                String.class,
                                "agent-appro",
                                d))
                .anySatisfy(m -> assertThat(m).contains("Appelez-le d'abord."));

        // Nouvelle demande, retirée par son auteur ; un autre agent ne peut pas la retirer.
        long again =
                json(move(d, "AGENT", "CRM_QUALIFIED").andExpect(status().isAccepted()))
                        .get("id")
                        .asLong();
        mockMvc.perform(as(post(REQS + "/" + again + "/cancel"), A, "AGENT", "autre-agent"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(REQS + "/" + again + "/cancel"), "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void aStaleRequestIsNotApplied_invalidMovesAreNotQueued_readOnlyIsRefused() throws Exception {
        activateWithApprovalOnQualify(true);
        long d = dossier();
        long id =
                json(move(d, "AGENT", "CRM_QUALIFIED").andExpect(status().isAccepted()))
                        .get("id")
                        .asLong();
        // Le dossier a bougé entre-temps : la demande n'est plus d'actualité.
        move(d, "MANAGER", "CRM_QUALIFYING").andExpect(status().isOk());
        mockMvc.perform(as(post(REQS + "/" + id + "/approve"), "MANAGER"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(get(REQS + "?dossierId=" + d), "MANAGER"))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));
        assertThat(statusOf(d)).isEqualTo("CRM_QUALIFYING");

        // Un passage inexistant n'est pas mis en attente : 400 comme d'habitude.
        long other = dossier();
        move(other, "AGENT", "CRM_CLOSED_WON").andExpect(status().isBadRequest());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM status_change_request WHERE dossier_id = ?",
                                Long.class,
                                other))
                .isZero();

        agencies.readOnly(A);
        move(other, "AGENT", "CRM_QUALIFIED").andExpect(status().isPaymentRequired());
    }

    @Test
    void v2AndBulkRoutes_waitForTheManagerToo() throws Exception {
        activateWithApprovalOnQualify(true);
        long d = dossier();
        Map<String, Object> bulk = Map.of("ids", List.of(d), "status", "QUALIFIED");

        // En groupe : le dossier est refusé avec la raison, rien ne bouge et rien n'est demandé.
        send(as(post("/api/v1/dossiers/bulk-assign"), "AGENT"), bulk)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(0))
                .andExpect(jsonPath("$.errors[0].message").value(containsString("manager")));
        assertThat(statusOf(d)).isEqualTo("CRM_NEW");
        mockMvc.perform(as(get(REQS + "?dossierId=" + d), "MANAGER"))
                .andExpect(jsonPath("$.length()").value(0));

        // v2 : une demande en attente, comme en v1.
        send(
                        as(patch("/api/v2/dossiers/" + d + "/status"), "AGENT"),
                        Map.of("statusCode", "CRM_QUALIFIED"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(statusOf(d)).isEqualTo("CRM_NEW");
        mockMvc.perform(as(get(REQS + "?dossierId=" + d), "MANAGER"))
                .andExpect(jsonPath("$.length()").value(1));

        // Un manager passe directement, par les deux routes.
        send(as(post("/api/v1/dossiers/bulk-assign"), "MANAGER"), bulk)
                .andExpect(jsonPath("$.successCount").value(1));
        assertThat(statusOf(d)).isEqualTo("CRM_QUALIFIED");
        long other = dossier();
        send(
                        as(patch("/api/v2/dossiers/" + other + "/status"), "MANAGER"),
                        Map.of("statusCode", "CRM_QUALIFIED"))
                .andExpect(status().isOk());
        assertThat(statusOf(other)).isEqualTo("CRM_QUALIFIED");
    }

    @Test
    void requiresApprovalMustBeYesOrNo_andTheTestSaysSo() throws Exception {
        Map<String, Object> def =
                objectMapper.convertValue(
                        json(
                                mockMvc.perform(
                                                as(
                                                        post(DEFS + "/from-system/CRM_LEAD_BUY"),
                                                        "ADMIN"))
                                        .andExpect(status().isCreated())),
                        Map.class);
        long id = ((Number) def.get("id")).longValue();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> moves = (List<Map<String, Object>>) def.get("transitionsJson");
        moves.stream()
                .filter(
                        t ->
                                "CRM_NEW".equals(t.get("fromState"))
                                        && "CRM_QUALIFIED".equals(t.get("toState")))
                .forEach(t -> t.put("requiresApproval", "peut-être"));
        send(as(put(DEFS + "/" + id), "ADMIN"), def).andExpect(status().isBadRequest());
        moves.stream()
                .filter(
                        t ->
                                "CRM_NEW".equals(t.get("fromState"))
                                        && "CRM_QUALIFIED".equals(t.get("toState")))
                .forEach(t -> t.put("requiresApproval", true));
        send(as(put(DEFS + "/" + id), "ADMIN"), def).andExpect(status().isOk());

        JsonNode agent =
                json(
                        send(
                                        as(post("/api/v1/workflow/simulations"), "ADMIN"),
                                        Map.of(
                                                "workflowDefinitionId", id,
                                                "simulationName", "Agent",
                                                "currentState", "CRM_NEW",
                                                "role", "AGENT",
                                                "testDataJson", Map.of()))
                                .andExpect(status().is2xxSuccessful()));
        agent.get("resultJson")
                .get("moves")
                .forEach(
                        m -> {
                            if ("CRM_QUALIFIED".equals(m.get("toState").asText())) {
                                assertThat(m.get("allowed").asBoolean()).isTrue();
                                assertThat(m.get("needsApproval").asBoolean()).isTrue();
                            }
                        });
    }
}
