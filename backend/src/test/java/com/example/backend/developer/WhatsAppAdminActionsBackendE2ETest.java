package com.example.backend.developer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : modèles WhatsApp de l'agence (versions et traductions, administrateur de l'agence),
 * diagnostics WhatsApp et état SSL de la marque blanche (plateforme). Pas de module.
 */
@BackendE2ETest
class WhatsAppAdminActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-WATPL-A";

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

    @Test
    void diagnosticsAndSslStatusBelongToThePlatform() throws Exception {
        Map<String, Object> dryRun = Map.of("phoneNumber", "+212600000000");
        send(as(post("/api/v1/admin/whatsapp/dry-run-send"), A, "ADMIN"), dryRun)
                .andExpect(status().isForbidden());
        send(as(post("/api/v1/admin/whatsapp/dry-run-send"), "PLATFORM", "SUPER_ADMIN"), dryRun)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canSend").value(false));
        send(as(post("/api/v1/admin/whatsapp/dry-run-send"), "PLATFORM", "SUPER_ADMIN"), Map.of())
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        as(
                                post("/api/v1/admin/whatsapp/quota-tier")
                                        .param("orgId", A)
                                        .param("tier", "3"),
                                A,
                                "ADMIN"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        as(
                                post("/api/v1/admin/whatsapp/quota-tier")
                                        .param("orgId", A)
                                        .param("tier", "3"),
                                "PLATFORM",
                                "SUPER_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value(3));
        mockMvc.perform(
                        as(
                                post("/api/v1/admin/whatsapp/quota-tier")
                                        .param("orgId", A)
                                        .param("tier", "9"),
                                "PLATFORM",
                                "SUPER_ADMIN"))
                .andExpect(status().isBadRequest());

        agencies.agency(A);
        String ssl = "/api/v1/admin/white-label/" + A + "/ssl";
        send(as(put(ssl), A, "ADMIN"), Map.of("status", "active"))
                .andExpect(status().isForbidden());
        // Agence sans marque blanche : rien à mettre à jour.
        send(as(put(ssl), "PLATFORM", "SUPER_ADMIN"), Map.of("status", "active"))
                .andExpect(status().isNotFound());
        send(
                        as(put("/api/v1/admin/white-label/" + A), "PLATFORM", "SUPER_ADMIN"),
                        Map.of("primaryColor", "#1976d2"))
                .andExpect(status().isOk());
        send(
                        as(put(ssl), "PLATFORM", "SUPER_ADMIN"),
                        Map.of(
                                "status",
                                "active",
                                "issuedAt",
                                "2026-12-01",
                                "expiresAt",
                                "2027-03-01"))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/admin/white-label/" + A), "PLATFORM", "SUPER_ADMIN"))
                .andExpect(jsonPath("$.sslCertificateStatus").value("active"))
                .andExpect(
                        jsonPath("$.sslCertificateExpiresAt")
                                .value(org.hamcrest.Matchers.startsWith("2027-03-01")));
        send(
                        as(put(ssl), "PLATFORM", "SUPER_ADMIN"),
                        Map.of("status", "active", "expiresAt", "demain"))
                .andExpect(status().isBadRequest());
        send(as(put(ssl), "PLATFORM", "SUPER_ADMIN"), Map.of("status", "tout va bien"))
                .andExpect(status().isBadRequest());
        send(as(put(ssl), "PLATFORM", "SUPER_ADMIN"), Map.of()).andExpect(status().isBadRequest());
    }
}
