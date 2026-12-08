package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.DataExportRequestEntity;
import com.example.backend.repository.DataExportRequestRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * Lot T4 : export complet des données d'une agence ({@code /api/v1/data-export}). La table n'a pas
 * de filtre d'agence : l'identifiant suffisait pour lire et télécharger l'export d'une autre.
 */
@BackendE2ETest
class DataExportAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-EXPORT-A";
    private static final String B = "ORG-EXPORT-B";

    @Autowired private DataExportRequestRepository exports;

    private Long completedExportOfA() throws Exception {
        Path file = Files.createTempFile("export_" + A, ".json");
        Files.writeString(file, "{\"dossiers\":[{\"leadName\":\"Client secret de A\"}]}");
        DataExportRequestEntity e = new DataExportRequestEntity();
        e.setOrgId(A);
        e.setRequestType("full");
        e.setRequesterEmail("admin@a.ma");
        e.setRequesterUserId("admin-a");
        e.setStatus("completed");
        e.setExportFilePath(file.toString());
        e.setDownloadUrlExpiresAt(LocalDateTime.now().plusDays(7));
        e.setCreatedAt(LocalDateTime.now());
        e.setUpdatedAt(LocalDateTime.now());
        return exports.saveAndFlush(e).getId();
    }

    @Test
    void anotherAgencyCanNeitherSeeNorDownloadTheExport() throws Exception {
        Long id = completedExportOfA();
        mockMvc.perform(
                        get("/api/v1/data-export/requests/" + id)
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "admin-b", "ADMIN")))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        get("/api/v1/data-export/download/" + id)
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "admin-b", "ADMIN")))
                .andExpect(status().isNotFound());
        assertThat(exports.findById(id).orElseThrow().getDownloadCount()).isZero();
    }

    @Test
    void onlyTheAgencyAdminExportsAndDownloads() throws Exception {
        Long id = completedExportOfA();
        mockMvc.perform(
                        post("/api/v1/data-export/request")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/api/v1/data-export/download/" + id)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-a", "AGENT")))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        post("/api/v1/data-export/request")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin-a", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"requestType\":\"full\"}"))
                .andExpect(status().isAccepted());
        mockMvc.perform(
                        get("/api/v1/data-export/download/" + id)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin-a", "ADMIN")))
                .andExpect(status().isOk());
    }
}
