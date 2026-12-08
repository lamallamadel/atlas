package com.example.backend.document;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Lot T4 : {@code POST /api/v1/documents/upload} — paquet de cas d'une route d'écriture. */
@BackendE2ETest
class DocumentUploadBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-UPLOAD-A";
    private static final String B = "ORG-UPLOAD-B";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private AgencyStates agencyStates;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private ResultActions upload(String org, String role, Long dossierId, MockMultipartFile file)
            throws Exception {
        return mockMvc.perform(
                multipart("/api/v1/documents/upload")
                        .file(file)
                        .param("dossierId", dossierId.toString())
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, "u-" + org, role)));
    }

    private static MockMultipartFile pdf() {
        return new MockMultipartFile(
                "file", "cin.pdf", "application/pdf", "%PDF-1.4 cin".getBytes());
    }

    @Test
    void agentUploadsToTheAgencysDossier_validFilesOnly() throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Client").persist();
        entityManager.flush();
        entityManager.clear();

        upload(B, "AGENT", d.getId(), pdf()).andExpect(status().isNotFound());
        upload(
                        A,
                        "AGENT",
                        d.getId(),
                        new MockMultipartFile("file", "vide.pdf", "application/pdf", new byte[0]))
                .andExpect(status().isBadRequest());
        upload(
                        A,
                        "AGENT",
                        d.getId(),
                        new MockMultipartFile(
                                "file", "x.exe", "application/x-msdownload", "MZ".getBytes()))
                .andExpect(status().isBadRequest());
        agencyStates.readOnly(A);
        upload(A, "AGENT", d.getId(), pdf()).andExpect(status().isPaymentRequired());
        agencyStates.active(A);
        mockMvc.perform(
                        get("/api/v1/documents/dossier/" + d.getId())
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-a", "AGENT")))
                .andExpect(jsonPath("$.content.length()").value(0));

        upload(A, "AGENT", d.getId(), pdf())
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.fileName").value("cin.pdf"));
        mockMvc.perform(
                        get("/api/v1/documents/dossier/" + d.getId())
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-a", "AGENT")))
                .andExpect(jsonPath("$.content.length()").value(1));
    }
}
