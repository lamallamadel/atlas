package com.example.backend.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** SF-29 EX-IAF-001 à 003 : fournisseur d'IA de l'agence et de la plateforme. */
@BackendE2ETest
class LlmProviderBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-LLM-A";

    @MockitoBean private LlmProviderCheckClient checkClient;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @BeforeEach
    void agencyActive() {
        agencies.active(A);
    }

    private String body(String key) throws Exception {
        return objectMapper.writeValueAsString(
                Map.of("provider", "ANTHROPIC", "model", "claude-test", "apiKey", key,
                        "transferAccepted", true));
    }

    @Test
    void adminSavesAndTheKeyNeverComesBack() throws Exception {
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-secret-123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("ANTHROPIC"))
                .andExpect(jsonPath("$.ownedByAgency").value(true))
                .andExpect(jsonPath("$.apiKey").doesNotExist());
        verify(checkClient).check(any());

        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "mona", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("claude-test"))
                .andExpect(jsonPath("$.apiKey").doesNotExist());
    }

    @Test
    void testCallsTheProviderButSavesNothing() throws Exception {
        mockMvc.perform(
                        post("/api/v1/integrations/llm/agency/test")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-try")))
                .andExpect(status().isNoContent());
        verify(checkClient).check(any());
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    void savingNeedsTheTransferAgreement() throws Exception {
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"provider\":\"ANTHROPIC\",\"model\":\"m\","
                                                + "\"apiKey\":\"sk-x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("LLM_TRANSFER_REQUIRED"));
        verify(checkClient, never()).check(any());
    }

    @Test
    void platformTeamReadsButDoesNotWrite() throws Exception {
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "root", "SUPER_ADMIN")))
                .andExpect(status().isNoContent());
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "root", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-x")))
                .andExpect(status().isForbidden());
    }

    @Test
    void agentCannotRead() throws Exception {
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent", "AGENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void anotherAgencyNeitherSeesNorRemovesIt() throws Exception {
        String b = "ORG-LLM-B";
        agencies.active(b);
        saveAs(A, "sk-de-a");
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, b)
                                .with(asUser(b, "admin-b", "ADMIN")))
                .andExpect(status().isNoContent());
        mockMvc.perform(
                        delete("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, b)
                                .with(asUser(b, "admin-b", "ADMIN")))
                .andExpect(status().isNoContent());
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN")))
                .andExpect(status().isOk());
    }

    /** EX-IAF-003 : chiffrée en base, et absente du journal de la plateforme. */
    @Test
    void theKeyIsEncryptedAtRestAndNeverInTheJournal() throws Exception {
        saveAs(A, "sk-secret-en-base");
        mockMvc.perform(
                        put("/api/v1/admin/llm/platform")
                                .header(TENANT_HEADER, "PLATFORM")
                                .with(asUser("PLATFORM", "root", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-secret-plateforme")))
                .andExpect(status().isOk());
        entityManager.flush();
        assertThat(
                        jdbc.queryForList(
                                "SELECT api_key_encrypted FROM llm_provider_config", String.class))
                .hasSizeGreaterThanOrEqualTo(2)
                .allSatisfy(k -> assertThat(k).isNotBlank().doesNotContain("sk-secret"));
        assertThat(jdbc.queryForList("SELECT * FROM platform_journal").toString())
                .contains("LLM_PLATFORM_SET")
                .doesNotContain("sk-secret");
    }

    private void saveAs(String org, String key) throws Exception {
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, org)
                                .with(asUser(org, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(key)))
                .andExpect(status().isOk());
    }

    @Test
    void managerCannotSave() throws Exception {
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "mona", "MANAGER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-x")))
                .andExpect(status().isForbidden());
        verify(checkClient, never()).check(any());
    }

    @Test
    void refusedKeyIsNotSavedAndReturnsItsCode() throws Exception {
        doThrow(new LlmProviderRefusal("LLM_KEY_REFUSED"))
                .when(checkClient)
                .check(any());
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-wrong")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        get("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    void readOnlyAgencyCannotSave() throws Exception {
        agencies.readOnly(A);
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-x")))
                .andExpect(status().isPaymentRequired());
        verify(checkClient, never()).check(any());
    }

    @Test
    void adminCanResetToTheAtlasDefault() throws Exception {
        mockMvc.perform(
                        put("/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-ok")))
                .andExpect(status().isOk());
        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                                        "/api/v1/integrations/llm/agency")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin", "ADMIN")))
                .andExpect(status().isNoContent());
    }

    @Test
    void platformRouteIsForSuperAdminOnly() throws Exception {
        mockMvc.perform(
                        put("/api/v1/admin/llm/platform")
                                .header(TENANT_HEADER, "PLATFORM")
                                .with(asUser("PLATFORM", "admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-x")))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdminSetsThePlatformDefaultAndTheJournalKeepsIt() throws Exception {
        mockMvc.perform(
                        put("/api/v1/admin/llm/platform")
                                .header(TENANT_HEADER, "PLATFORM")
                                .with(asUser("PLATFORM", "root", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body("sk-platform")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiKey").doesNotExist());
        mockMvc.perform(
                        get("/api/v1/admin/journal?action=LLM_PLATFORM_SET")
                                .header(TENANT_HEADER, "PLATFORM")
                                .with(asUser("PLATFORM", "root", "SUPER_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].action").value("LLM_PLATFORM_SET"));
    }
}
