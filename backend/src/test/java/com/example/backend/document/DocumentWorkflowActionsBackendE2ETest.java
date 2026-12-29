package com.example.backend.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.WorkflowTemplateRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : circuits de validation des documents ({@code /api/document-workflows}) — modèles,
 * circuit, décisions (unitaire et groupée), versions. Paquet de cas des routes d'écriture.
 */
@BackendE2ETest
class DocumentWorkflowActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-DOCWF-A";
    private static final String B = "ORG-DOCWF-B";
    private static final String BASE = "/api/document-workflows";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private WorkflowTemplateRepository templates;
    @Autowired private com.example.backend.service.FileStorageStrategy fileStorageStrategy;

    private <
                    T extends
                            org.springframework.test.web.servlet.request
                                                    .AbstractMockHttpServletRequestBuilder<
                                            ?>>
            T as(T b, String org, String sub, String... roles) {
        b.header(TENANT_HEADER, org).with(asUser(org, sub, roles));
        return b;
    }

    private ResultActions json(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private Long document(String org) throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(org).withLeadName("Doc").persist();
        MockMultipartFile file =
                new MockMultipartFile(
                        "file", "mandat.pdf", "application/pdf", "%PDF-1.4 x".getBytes());
        return read(mockMvc.perform(
                                as(
                                                multipart("/api/v1/documents/upload")
                                                        .file(file)
                                                        .param("dossierId", d.getId().toString()),
                                                org,
                                                "agent-" + org,
                                                "AGENT")
                                        .header("X-User-Id", "agent-" + org))
                        .andExpect(status().is2xxSuccessful()))
                .get("id")
                .asLong();
    }

    private Long template(String org, List<String> approvers) throws Exception {
        return read(json(
                                as(post(BASE + "/templates"), org, "admin-" + org, "ADMIN")
                                        .header("X-User-Id", "admin-" + org),
                                Map.of(
                                        "templateName",
                                        "Validation mandat",
                                        "category",
                                        "MANDATE",
                                        "workflowType",
                                        "MANDATE",
                                        "stepsDefinition",
                                        List.of(
                                                Map.of(
                                                        "stepName",
                                                        "Visa du manager",
                                                        "stepType",
                                                        "APPROVAL",
                                                        "assignedApprovers",
                                                        approvers,
                                                        "approvalsRequired",
                                                        1))))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.isSystemTemplate").value(false))
                        .andExpect(jsonPath("$.orgId").value(org)))
                .get("id")
                .asLong();
    }

    private JsonNode startedWorkflow(String org, List<String> approvers) throws Exception {
        Long doc = document(org);
        Long tpl = template(org, approvers);
        Long wf =
                read(json(
                                        as(post(BASE), org, "agent-" + org, "AGENT")
                                                .header("X-User-Id", "agent-" + org),
                                        Map.of(
                                                "documentId",
                                                doc,
                                                "templateId",
                                                tpl,
                                                "workflowName",
                                                "Mandat exclusif",
                                                "workflowType",
                                                "MANDATE"))
                                .andExpect(status().is2xxSuccessful()))
                        .get("id")
                        .asLong();
        return read(
                mockMvc.perform(
                                as(post(BASE + "/" + wf + "/start"), org, "agent-" + org, "AGENT")
                                        .header("X-User-Id", "agent-" + org))
                        .andExpect(status().isOk()));
    }

    private Long pendingApprovalOf(String org, String approver) throws Exception {
        JsonNode pending =
                read(
                        mockMvc.perform(
                                        as(
                                                        get(BASE + "/approvals/pending"),
                                                        org,
                                                        approver,
                                                        "MANAGER")
                                                .header("X-User-Id", approver))
                                .andExpect(status().isOk()));
        assertThat(pending.size()).as("demandes en attente de " + approver).isEqualTo(1);
        return pending.get(0).get("id").asLong();
    }

    @Test
    void approval_onlyByTheDesignatedApprover_once_withARealDecision() throws Exception {
        JsonNode wf = startedWorkflow(A, List.of("manager-a"));
        Long workflowId = wf.get("id").asLong();
        Long approval = pendingApprovalOf(A, "manager-a");
        String url = BASE + "/approvals/" + approval;
        Map<String, Object> approve = Map.of("decision", "APPROVED", "comments", "OK");

        // Relancer un circuit déjà démarré : refusé, pas une erreur serveur.
        mockMvc.perform(
                        as(post(BASE + "/" + workflowId + "/start"), A, "agent-" + A, "AGENT")
                                .header("X-User-Id", "agent-" + A))
                .andExpect(status().isConflict());
        // Un autre membre de l'agence, une autre agence : refusés.
        json(as(post(url), A, "agent-x", "AGENT").header("X-User-Id", "agent-x"), approve)
                .andExpect(status().isForbidden());
        json(as(post(url), B, "manager-a", "MANAGER").header("X-User-Id", "manager-a"), approve)
                .andExpect(status().isNotFound());
        // Une « décision » qui n'en est pas une.
        json(
                        as(post(url), A, "manager-a", "MANAGER").header("X-User-Id", "manager-a"),
                        Map.of("decision", "PENDING"))
                .andExpect(status().isBadRequest());

        json(as(post(url), A, "manager-a", "MANAGER").header("X-User-Id", "manager-a"), approve)
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(get(BASE + "/" + workflowId), A, "agent-" + A, "AGENT")
                                .header("X-User-Id", "agent-" + A))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        // Rejouée : déjà décidée, refusée proprement.
        json(as(post(url), A, "manager-a", "MANAGER").header("X-User-Id", "manager-a"), approve)
                .andExpect(status().isConflict());
    }

    @Test
    void bulkApproval_decidesOnlyTheCallersOwnRequests_andSaysWhatItDid() throws Exception {
        startedWorkflow(A, List.of("manager-a"));
        Long mine = pendingApprovalOf(A, "manager-a");
        startedWorkflow(A, List.of("manager-b"));
        Long notMine = pendingApprovalOf(A, "manager-b");

        json(
                        as(post(BASE + "/approvals/bulk"), A, "manager-a", "MANAGER")
                                .header("X-User-Id", "manager-a"),
                        Map.of("approvalIds", List.of(mine, notMine), "decision", "APPROVED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decided").value(1))
                .andExpect(jsonPath("$.refused[0]").value(notMine));
        // La demande de manager-b est toujours en attente.
        assertThat(pendingApprovalOf(A, "manager-b")).isEqualTo(notMine);
    }

    @Test
    void templates_belongToTheAgency_systemTemplatesStayUntouched() throws Exception {
        Long tpl = template(A, List.of("manager-a"));
        String url = BASE + "/templates/" + tpl;

        // Données manquantes ou étape inconnue : 400, rien d'enregistré (avant : 500).
        long templatesBefore = templates.count();
        json(
                        as(post(BASE + "/templates"), A, "admin-a", "ADMIN")
                                .header("X-User-Id", "admin-a"),
                        Map.of("templateName", "Sans type"))
                .andExpect(status().isBadRequest());
        json(
                        as(post(BASE + "/templates"), A, "admin-a", "ADMIN")
                                .header("X-User-Id", "admin-a"),
                        Map.of(
                                "templateName",
                                "Étape inconnue",
                                "workflowType",
                                "MANDATE",
                                "stepsDefinition",
                                List.of(Map.of("stepName", "?", "stepType", "TELEPORT"))))
                .andExpect(status().isBadRequest());
        assertThat(templates.count()).isEqualTo(templatesBefore);

        // Autre agence : introuvable.
        json(
                        as(put(url), B, "admin-b", "ADMIN"),
                        Map.of(
                                "templateName",
                                "Piraté",
                                "workflowType",
                                "MANDATE",
                                "stepsDefinition",
                                List.of()))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(url), B, "admin-b", "ADMIN")).andExpect(status().isNotFound());
        // Un identifiant forcé à la création ne réécrit pas un modèle existant.
        Long systemId =
                templates.findAll().stream()
                        .filter(t -> Boolean.TRUE.equals(t.getIsSystemTemplate()))
                        .findFirst()
                        .map(t -> t.getId())
                        .orElse(null);
        if (systemId != null) {
            String before = templates.findById(systemId).orElseThrow().getTemplateName();
            json(
                            as(post(BASE + "/templates"), A, "admin-a", "ADMIN")
                                    .header("X-User-Id", "admin-a"),
                            Map.of(
                                    "id",
                                    systemId,
                                    "templateName",
                                    "Écrasé",
                                    "workflowType",
                                    "MANDATE",
                                    "stepsDefinition",
                                    List.of()))
                    .andExpect(status().isCreated())
                    .andExpect(
                            jsonPath("$.id").value(org.hamcrest.Matchers.not(systemId.intValue())));
            assertThat(templates.findById(systemId).orElseThrow().getTemplateName())
                    .isEqualTo(before);
        }

        json(
                        as(put(url), A, "admin-a", "ADMIN"),
                        Map.of(
                                "templateName",
                                "Validation mandat (2 visas)",
                                "workflowType",
                                "MANDATE",
                                "stepsDefinition",
                                List.of()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateName").value("Validation mandat (2 visas)"));
        mockMvc.perform(as(delete(url), A, "admin-a", "ADMIN")).andExpect(status().isNoContent());
        assertThat(templates.findById(tpl).orElseThrow().getIsActive()).isFalse();
    }

    @Test
    void versions_ofTheAgencysDocument_restoreAndCompare() throws Exception {
        Long doc = document(A);
        String versions = BASE + "/documents/" + doc + "/versions";
        for (String content : List.of("v1", "v2")) {
            mockMvc.perform(
                            as(
                                            multipart(versions)
                                                    .file(
                                                            new MockMultipartFile(
                                                                    "file",
                                                                    "mandat.pdf",
                                                                    "application/pdf",
                                                                    ("%PDF " + content).getBytes()))
                                                    .param("versionNotes", content),
                                            A,
                                            "agent-a",
                                            "AGENT")
                                    .header("X-User-Id", "agent-a"))
                    .andExpect(status().isCreated());
        }
        // Document d'une autre agence : introuvable (avant : 500).
        mockMvc.perform(
                        as(
                                        multipart(versions)
                                                .file(
                                                        new MockMultipartFile(
                                                                "file",
                                                                "x.pdf",
                                                                "application/pdf",
                                                                "%PDF x".getBytes())),
                                        B,
                                        "agent-b",
                                        "AGENT")
                                .header("X-User-Id", "agent-b"))
                .andExpect(status().isNotFound());

        JsonNode list =
                read(
                        mockMvc.perform(
                                as(get(versions), A, "agent-a", "AGENT")
                                        .header("X-User-Id", "agent-a")));
        int first = list.get(list.size() - 1).get("versionNumber").asInt();
        int last = list.get(0).get("versionNumber").asInt();
        // Le fichier est dans le stockage d'Atlas, celui qui est gardé et sauvegardé.
        try (var in = fileStorageStrategy.retrieve(list.get(0).get("storagePath").asText())) {
            assertThat(new String(in.readAllBytes())).isEqualTo("%PDF v2");
        }
        json(
                        as(post(BASE + "/documents/versions/compare"), A, "agent-a", "AGENT"),
                        Map.of("documentId", doc, "fromVersion", first, "toVersion", last))
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(post(versions + "/" + first + "/restore"), A, "agent-a", "AGENT")
                                .header("X-User-Id", "agent-a"))
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(get(versions + "/current"), A, "agent-a", "AGENT")
                                .header("X-User-Id", "agent-a"))
                .andExpect(status().isOk());
        // Version inexistante : 404, pas 500.
        mockMvc.perform(
                        as(post(versions + "/99/restore"), A, "agent-a", "AGENT")
                                .header("X-User-Id", "agent-a"))
                .andExpect(status().isNotFound());
    }
}
