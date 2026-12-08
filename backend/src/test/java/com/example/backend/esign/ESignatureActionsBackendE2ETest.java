package com.example.backend.esign;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ContractTemplateEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.ContractTemplateRepository;
import com.example.backend.repository.SignatureRequestRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Lot T4 : demandes de signature et modèles de contrat ({@code /api/v1/esignature}). */
@BackendE2ETest
class ESignatureActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ESIGN-ACT-A";
    private static final String B = "ORG-ESIGN-ACT-B";
    private static final String BASE = "/api/v1/esignature";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ContractTemplateRepository contractTemplates;
    @Autowired private SignatureRequestRepository signatureRequests;
    @Autowired private AgencyStates agencyStates;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private ResultActions call(
            MockHttpServletRequestBuilder b, String org, String role, Object body)
            throws Exception {
        b.header(TENANT_HEADER, org)
                .header("X-User-Id", role + "-" + org)
                .with(asUser(org, role.toLowerCase() + "-" + org, role));
        if (body != null) {
            b.contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(body));
        }
        return mockMvc.perform(b);
    }

    private ContractTemplateEntity contract(String org) {
        ContractTemplateEntity t = new ContractTemplateEntity();
        t.setOrgId(org);
        t.setTemplateName("Mandat exclusif");
        t.setTemplateType("MANDATE");
        t.setFileName("mandat.pdf");
        t.setStoragePath("templates/" + org + "/mandat.pdf");
        t.setIsActive(true);
        return contractTemplates.saveAndFlush(t);
    }

    private Map<String, Object> requestFor(Long dossierId, Long templateId) {
        return new java.util.HashMap<>(
                Map.of(
                        "dossierId",
                        dossierId,
                        "templateId",
                        templateId,
                        "subject",
                        "Signature du mandat",
                        "signers",
                        List.of(Map.of("name", "Nadia I.", "email", "nadia@exemple.ma"))));
    }

    @Test
    void signatureRequest_forTheAgencysDossierAndTemplate_sentOnlyWhenDocuSignIsConfigured()
            throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Nadia").persist();
        ContractTemplateEntity mine = contract(A);
        ContractTemplateEntity theirs = contract(B);
        Long theirOther = contract(B).getId();
        // Le cache de session ignore le filtre d'agence : on le vide avant d'appeler en tant que B.
        entityManager.flush();
        entityManager.clear();
        String url = BASE + "/signature-requests";

        // Données manquantes, dossier ou modèle d'une autre agence : refusés, rien d'enregistré.
        call(post(url), A, "AGENT", Map.of("dossierId", d.getId()))
                .andExpect(status().isBadRequest());
        call(post(url), B, "AGENT", requestFor(d.getId(), theirOther))
                .andExpect(status().isNotFound());
        call(post(url), A, "AGENT", requestFor(d.getId(), theirs.getId()))
                .andExpect(status().isNotFound());
        // Module coupé, lecture seule.
        agencyStates.moduleOff(A, Feature.ADDON_ESIGN);
        call(post(url), A, "AGENT", requestFor(d.getId(), mine.getId()))
                .andExpect(status().isForbidden());
        agencyStates.moduleOn(A, Feature.ADDON_ESIGN);
        agencyStates.readOnly(A);
        call(post(url), A, "AGENT", requestFor(d.getId(), mine.getId()))
                .andExpect(status().isPaymentRequired());
        agencyStates.active(A);
        assertThat(signatureRequests.findAll().stream().filter(r -> A.equals(r.getOrgId())))
                .isEmpty();

        Long id =
                objectMapper
                        .readTree(
                                call(post(url), A, "AGENT", requestFor(d.getId(), mine.getId()))
                                        .andExpect(status().isCreated())
                                        .andExpect(jsonPath("$.status").value("PENDING"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("id")
                        .asLong();

        // Envoi : autre agence → 404 ; DocuSign non configuré ici → 503 clair (avant : 500).
        call(post(url + "/" + id + "/send"), B, "AGENT", null).andExpect(status().isNotFound());
        call(post(url + "/" + id + "/send"), A, "AGENT", null)
                .andExpect(status().isServiceUnavailable())
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        org.hamcrest.Matchers.containsString(
                                                "ESIGN_NOT_CONFIGURED")));
        assertThat(signatureRequests.findById(id).orElseThrow().getStatus().name())
                .isEqualTo("PENDING");
    }

    @Test
    void contractTemplates_updatedAndRemovedByTheAgencyAdminOnly() throws Exception {
        ContractTemplateEntity t = contract(A);
        String url = BASE + "/templates/" + t.getId();
        Map<String, Object> update =
                Map.of("templateName", "Mandat exclusif 2027", "templateType", "MANDATE");

        call(put(url), A, "AGENT", update).andExpect(status().isForbidden());
        call(put(url), B, "ADMIN", update).andExpect(status().isNotFound());
        call(put(url), A, "ADMIN", Map.of("templateType", "MANDATE"))
                .andExpect(status().isBadRequest());
        call(delete(url), A, "AGENT", null).andExpect(status().isForbidden());
        call(delete(url), B, "ADMIN", null).andExpect(status().isNotFound());

        call(put(url), A, "ADMIN", update)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templateName").value("Mandat exclusif 2027"));
        call(delete(url), A, "ADMIN", null).andExpect(status().isNoContent());
        assertThat(contractTemplates.findById(t.getId()).orElseThrow().getIsActive()).isFalse();
        // Retiré : il n'est plus proposé.
        call(get(BASE + "/templates"), A, "AGENT", null)
                .andExpect(jsonPath("$[?(@.id == " + t.getId() + ")]").isEmpty());
    }
}
