package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WorkflowDefinition;
import com.example.backend.repository.WorkflowDefinitionRepository;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : workflows personnalisés ({@code /api/v1/workflow/definitions}, simulations, modèles).
 * Cycle brouillon → publié (structure validée) → actif (un seul par type de dossier) ; nouvelle
 * version depuis un publié. Administrateur seulement. Pas de module.
 */
@BackendE2ETest
class WorkflowDefinitionActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-WFDEF-A";
    private static final String B = "ORG-WFDEF-B";
    private static final String BASE = "/api/v1/workflow/definitions";

    @Autowired private AgencyStates agencies;
    @Autowired private WorkflowDefinitionRepository definitions;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> validDefinition(String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("caseType", "WFDEF_SALE");
        body.put(
                "statesJson",
                List.of(
                        Map.of("stateCode", "NEW", "stateName", "Nouveau"),
                        Map.of("stateCode", "WON", "stateName", "Gagné")));
        body.put(
                "transitionsJson",
                List.of(Map.of("fromState", "NEW", "toState", "WON", "label", "Gagner")));
        body.put("initialState", "NEW");
        body.put("finalStates", "WON");
        return body;
    }

    private Long create(String org, Map<String, Object> body) throws Exception {
        return read(send(as(post(BASE), org, "ADMIN"), body).andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private WorkflowDefinition stored(Long id) {
        entityManager.flush();
        entityManager.clear();
        return definitions.findById(id).orElseThrow();
    }

    @Test
    void draftIsPublishedActivatedAndReplacedByANewVersion() throws Exception {
        Long v1 = create(A, validDefinition("Vente"));
        send(as(put(BASE + "/" + v1), A, "ADMIN"), validDefinition("Vente standard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Vente standard"));
        mockMvc.perform(as(post(BASE + "/" + v1 + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPublished").value(true));
        mockMvc.perform(as(post(BASE + "/" + v1 + "/activate"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        Long v2 =
                read(mockMvc.perform(as(post(BASE + "/" + v1 + "/version"), A, "ADMIN"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.isActive").value(false))
                                .andExpect(jsonPath("$.isPublished").value(false)))
                        .get("id")
                        .asLong();
        mockMvc.perform(as(post(BASE + "/" + v2 + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/" + v2 + "/activate"), A, "ADMIN"))
                .andExpect(status().isOk());

        assertThat(stored(v1).getIsActive()).as("un seul workflow actif par type").isFalse();
        assertThat(stored(v2).getIsActive()).isTrue();
        assertThat(stored(v2).getVersion()).isEqualTo(stored(v1).getVersion() + 1);

        mockMvc.perform(as(delete(BASE + "/" + v1), A, "ADMIN")).andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        assertThat(definitions.findById(v1)).isEmpty();
    }

    @Test
    void creatingOrEditingCannotSkipPublicationOrActivation() throws Exception {
        Map<String, Object> invalid =
                new HashMap<>(Map.of("name", "Vide", "caseType", "WFDEF_SALE"));
        invalid.put("isActive", true);
        invalid.put("isPublished", true);
        Long id = create(A, invalid);
        assertThat(stored(id).getIsPublished()).as("créé en brouillon").isFalse();
        assertThat(stored(id).getIsActive()).isFalse();

        send(as(put(BASE + "/" + id), A, "ADMIN"), invalid).andExpect(status().isOk());
        assertThat(stored(id).getIsPublished()).as("reste un brouillon").isFalse();
        assertThat(stored(id).getIsActive()).isFalse();

        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isBadRequest());
        assertThat(stored(id).getIsPublished()).isFalse();
    }

    @Test
    void stepsOutOfOrderAreConflicts() throws Exception {
        Long draft = create(A, validDefinition("Brouillon"));
        mockMvc.perform(as(post(BASE + "/" + draft + "/activate"), A, "ADMIN"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(post(BASE + "/" + draft + "/version"), A, "ADMIN"))
                .andExpect(status().isConflict());

        mockMvc.perform(as(post(BASE + "/" + draft + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk());
        send(as(put(BASE + "/" + draft), A, "ADMIN"), validDefinition("Modifié"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(post(BASE + "/" + draft + "/activate"), A, "ADMIN"))
                .andExpect(status().isOk());
        mockMvc.perform(as(delete(BASE + "/" + draft), A, "ADMIN"))
                .andExpect(status().isConflict());
        assertThat(stored(draft).getName()).isEqualTo("Brouillon");
    }

    @Test
    void missingFieldsAreRefused() throws Exception {
        send(as(post(BASE), A, "ADMIN"), Map.of("caseType", "WFDEF_SALE"))
                .andExpect(status().isBadRequest());
        send(as(post(BASE), A, "ADMIN"), Map.of("name", "Sans type"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyTheAdminChangesWorkflows() throws Exception {
        Long id = create(A, validDefinition("Admin"));
        for (String role : List.of("AGENT", "MANAGER")) {
            send(as(post(BASE), A, role), validDefinition("Par " + role))
                    .andExpect(status().isForbidden());
            send(as(put(BASE + "/" + id), A, role), validDefinition("x"))
                    .andExpect(status().isForbidden());
            for (String action : List.of("/publish", "/activate", "/version")) {
                mockMvc.perform(as(post(BASE + "/" + id + action), A, role))
                        .andExpect(status().isForbidden());
            }
            mockMvc.perform(as(delete(BASE + "/" + id), A, role)).andExpect(status().isForbidden());
        }
        assertThat(stored(id).getIsPublished()).isFalse();
    }

    @Test
    void anotherAgencyCannotTouchTheWorkflowsOfA() throws Exception {
        Long id = create(A, validDefinition("De A"));
        entityManager.flush();
        entityManager.clear();

        send(as(put(BASE + "/" + id), B, "ADMIN"), validDefinition("Pris"))
                .andExpect(status().isNotFound());
        for (String action : List.of("/publish", "/activate", "/version")) {
            mockMvc.perform(as(post(BASE + "/" + id + action), B, "ADMIN"))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(as(delete(BASE + "/" + id), B, "ADMIN")).andExpect(status().isNotFound());
        send(
                        as(post("/api/v1/workflow/simulations"), B, "ADMIN"),
                        Map.of(
                                "workflowDefinitionId",
                                id,
                                "simulationName",
                                "Essai",
                                "currentState",
                                "NEW",
                                "testDataJson",
                                Map.of()))
                .andExpect(status().isNotFound());
        assertThat(stored(id).getName()).isEqualTo("De A");
    }

    @Test
    void theAdminSimulatesAWorkflow() throws Exception {
        Long id = create(A, validDefinition("Simulé"));
        Map<String, Object> run =
                Map.of(
                        "workflowDefinitionId",
                        id,
                        "simulationName",
                        "Essai",
                        "currentState",
                        "NEW",
                        "testDataJson",
                        Map.of("leadName", "Client"));
        Long simulation =
                read(send(as(post("/api/v1/workflow/simulations"), A, "ADMIN"), run)
                                .andExpect(status().is2xxSuccessful()))
                        .get("id")
                        .asLong();
        mockMvc.perform(as(get("/api/v1/workflow/simulations/" + simulation), A, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workflowDefinitionId").value(id));

        send(as(post("/api/v1/workflow/simulations"), A, "AGENT"), run)
                .andExpect(status().isForbidden());
        send(
                        as(post("/api/v1/workflow/simulations"), A, "ADMIN"),
                        Map.of("workflowDefinitionId", id, "simulationName", "Incomplet"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void platformTemplatesAreCopiedIntoTheAgencyNeverChanged() throws Exception {
        String templates = "/api/v1/workflow/templates";
        mockMvc.perform(as(post(templates + "/seed"), A, "ADMIN")).andExpect(status().isOk());
        entityManager.flush();
        long count = definitions.findAllTemplates().size();
        mockMvc.perform(as(post(templates + "/seed"), B, "ADMIN")).andExpect(status().isOk());
        entityManager.flush();
        assertThat(definitions.findAllTemplates()).as("semés une seule fois").hasSize((int) count);

        Long template =
                read(mockMvc.perform(as(get(templates), A, "AGENT")).andExpect(status().isOk()))
                        .get(0)
                        .get("id")
                        .asLong();
        Long copy =
                read(mockMvc.perform(
                                        as(
                                                post(templates + "/" + template + "/instantiate")
                                                        .param("name", "Ma vente"),
                                                A,
                                                "ADMIN"))
                                .andExpect(status().is2xxSuccessful()))
                        .get("id")
                        .asLong();
        assertThat(stored(copy).getOrgId()).isEqualTo(A);
        assertThat(stored(copy).getIsActive()).isFalse();

        send(as(put(BASE + "/" + template), A, "ADMIN"), validDefinition("Modèle pris"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/" + template), A, "ADMIN"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(post(templates + "/" + template + "/instantiate"), A, "AGENT"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(templates + "/seed"), A, "AGENT"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post(templates + "/" + copy + "/instantiate"), A, "ADMIN"))
                .andExpect(status().isNotFound());
    }

    @Test
    void aReadOnlyAgencyChangesNoWorkflow() throws Exception {
        Long id = create(A, validDefinition("Avant"));
        agencies.readOnly(A);

        send(as(post(BASE), A, "ADMIN"), validDefinition("Après"))
                .andExpect(status().isPaymentRequired());
        send(as(put(BASE + "/" + id), A, "ADMIN"), validDefinition("Après"))
                .andExpect(status().isPaymentRequired());
        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
        assertThat(stored(id).getName()).isEqualTo("Avant");
    }
}
