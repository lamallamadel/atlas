package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Écran « Règles et modèles » : l'administrateur part du workflow standard d'un type de dossier
 * (mêmes codes de statut), modifie les passages permis et qui peut les faire, publie, active ; le
 * dossier suit les nouvelles règles ; il revient au standard en désactivant. Garde-fous : pas de
 * statut inconnu, pas d'activation qui laisserait des dossiers ouverts dans un statut disparu.
 */
@BackendE2ETest
class AgencyWorkflowEditorBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-WF-EDIT-A";
    private static final String B = "ORG-WF-EDIT-B";
    private static final String BASE = "/api/v1/workflow/definitions";

    @Autowired private AgencyStates agencies;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long dossier(String org) throws Exception {
        return json(send(
                                as(post("/api/v1/dossiers"), org, "ADMIN"),
                                Map.of(
                                        "leadName",
                                        "Acheteur règles",
                                        "leadPhone",
                                        "+212600001111",
                                        "caseType",
                                        "CRM_LEAD_BUY"))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private List<String> targets(String org, long dossier) throws Exception {
        JsonNode t =
                json(
                        mockMvc.perform(
                                        as(
                                                get("/api/v1/dossiers/" + dossier + "/transitions"),
                                                org,
                                                "ADMIN"))
                                .andExpect(status().isOk()));
        List<String> codes = new ArrayList<>();
        t.get("transitions").forEach(o -> codes.add(o.get("statusCode").asText()));
        return codes;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> asMap(JsonNode node) {
        return objectMapper.convertValue(node, Map.class);
    }

    @Test
    void draftFromStandard_edited_published_activated_thenBackToStandard() throws Exception {
        long d = dossier(A);
        assertThat(targets(A, d)).contains("CRM_QUALIFYING", "CRM_VISIT_PLANNED");

        // Agent : pas d'édition ; autre agence : ne voit pas le brouillon.
        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), A, "AGENT"))
                .andExpect(status().isForbidden());
        agencies.readOnly(A);
        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
        agencies.active(A);
        mockMvc.perform(as(post(BASE + "/from-system/UNKNOWN_TYPE"), A, "ADMIN"))
                .andExpect(status().isNotFound());

        JsonNode draft =
                json(
                        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), A, "ADMIN"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.isPublished").value(false))
                                .andExpect(jsonPath("$.isActive").value(false))
                                .andExpect(jsonPath("$.initialState").value("CRM_NEW")));
        long id = draft.get("id").asLong();
        List<String> codes = new ArrayList<>();
        draft.get("statesJson").forEach(s -> codes.add(s.get("stateCode").asText()));
        assertThat(codes)
                .containsExactlyInAnyOrderElementsOf(
                        DossierWorkflowCatalog.systemWorkflow("CRM_LEAD_BUY")
                                .orElseThrow()
                                .stateCodes());
        mockMvc.perform(as(get(BASE + "/" + id), B, "ADMIN")).andExpect(status().isNotFound());

        // Règle de l'agence : depuis « Nouveau », plus de visite directe.
        Map<String, Object> body = asMap(draft);
        List<Map<String, Object>> transitions =
                new ArrayList<>((List<Map<String, Object>>) body.get("transitionsJson"));
        transitions.removeIf(
                t ->
                        "CRM_NEW".equals(t.get("fromState"))
                                && "CRM_VISIT_PLANNED".equals(t.get("toState")));
        body.put("transitionsJson", transitions);
        send(as(put(BASE + "/" + id), A, "ADMIN"), body).andExpect(status().isOk());

        // Activer avant de publier : refusé.
        mockMvc.perform(as(post(BASE + "/" + id + "/activate"), A, "ADMIN"))
                .andExpect(status().isConflict());
        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/" + id + "/activate"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        assertThat(targets(A, d)).contains("CRM_QUALIFYING").doesNotContain("CRM_VISIT_PLANNED");
        // L'autre agence garde le standard.
        assertThat(targets(B, dossier(B))).contains("CRM_VISIT_PLANNED");

        // Retour au standard.
        mockMvc.perform(as(post(BASE + "/" + id + "/deactivate"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
        assertThat(targets(A, d)).contains("CRM_VISIT_PLANNED");
        mockMvc.perform(as(post(BASE + "/" + id + "/deactivate"), B, "ADMIN"))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownStatusOrDanglingMove_refusedAtPublish() throws Exception {
        JsonNode draft =
                json(
                        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), A, "ADMIN"))
                                .andExpect(status().isCreated()));
        long id = draft.get("id").asLong();
        Map<String, Object> body = asMap(draft);
        List<Map<String, Object>> transitions =
                new ArrayList<>((List<Map<String, Object>>) body.get("transitionsJson"));
        transitions.add(
                Map.of(
                        "fromState",
                        "CRM_NEW",
                        "toState",
                        "MON_STATUT",
                        "allowedRoles",
                        List.of("ADMIN"),
                        "isActive",
                        true));
        body.put("transitionsJson", transitions);
        send(as(put(BASE + "/" + id), A, "ADMIN"), body).andExpect(status().isOk());

        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("MON_STATUT")));
    }

    @Test
    void activationRefused_whenOpenDossiersSitInARemovedStatus() throws Exception {
        long d = dossier(A);
        send(
                        as(patch("/api/v1/dossiers/" + d + "/status"), A, "ADMIN"),
                        Map.of("statusCode", "CRM_QUALIFYING"))
                .andExpect(status().isOk());

        JsonNode draft =
                json(
                        mockMvc.perform(as(post(BASE + "/from-system/CRM_LEAD_BUY"), A, "ADMIN"))
                                .andExpect(status().isCreated()));
        long id = draft.get("id").asLong();
        Map<String, Object> body = asMap(draft);
        List<Map<String, Object>> states =
                new ArrayList<>((List<Map<String, Object>>) body.get("statesJson"));
        states.removeIf(s -> "CRM_QUALIFYING".equals(s.get("stateCode")));
        List<Map<String, Object>> transitions =
                new ArrayList<>((List<Map<String, Object>>) body.get("transitionsJson"));
        transitions.removeIf(
                t ->
                        "CRM_QUALIFYING".equals(t.get("fromState"))
                                || "CRM_QUALIFYING".equals(t.get("toState")));
        body.put("statesJson", states);
        body.put("transitionsJson", transitions);
        send(as(put(BASE + "/" + id), A, "ADMIN"), body).andExpect(status().isOk());
        mockMvc.perform(as(post(BASE + "/" + id + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk());

        mockMvc.perform(as(post(BASE + "/" + id + "/activate"), A, "ADMIN"))
                .andExpect(status().isConflict())
                .andExpect(
                        content().string(org.hamcrest.Matchers.containsString("CRM_QUALIFYING")));
        assertThat(targets(A, d)).contains("CRM_QUALIFIED");
    }

    @Autowired private com.example.backend.repository.WorkflowDefinitionRepository definitions;

    /**
     * Ancienne ligne écrite avec les codes NEW, WON… : sans effet, elle figeait tous les dossiers.
     */
    @Test
    void oldActiveDefinition_withUnknownStatuses_isIgnored() throws Exception {
        var old = new com.example.backend.entity.WorkflowDefinition();
        old.setOrgId(A);
        old.setName("Standard Lead Buy Workflow");
        old.setCaseType("CRM_LEAD_BUY");
        old.setVersion(1);
        old.setIsActive(true);
        old.setIsPublished(true);
        old.setIsTemplate(false);
        old.setInitialState("NEW");
        old.setStatesJson(List.of(Map.of("stateCode", "NEW"), Map.of("stateCode", "WON")));
        old.setTransitionsJson(List.of(Map.of("fromState", "NEW", "toState", "WON")));
        definitions.saveAndFlush(old);

        org.assertj.core.api.Assertions.assertThat(targets(A, dossier(A)))
                .contains("CRM_QUALIFYING", "CRM_VISIT_PLANNED");
    }
}
