package com.example.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Rapports et suivi des envois : qui peut les lire, et pour quelle agence. */
@BackendE2ETest
class ReportingAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "reports-org";
    private static final String OTHER = "reports-autre";

    private ResultActions as(MockHttpServletRequestBuilder b, String role) throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", ORG).with(jwtAs(ORG, "u-" + role.toLowerCase(), role)));
    }

    @Test
    void suiviDesEnvoisReserveAuxAdministrateurs() throws Exception {
        as(get("/api/v1/reports/observability/metrics"), "AGENT").andExpect(status().isForbidden());
        as(get("/api/v1/reports/observability/metrics"), "MANAGER")
                .andExpect(status().isForbidden());
        as(get("/api/v1/reports/observability/metrics/export"), "AGENT")
                .andExpect(status().isForbidden());
        as(get("/api/v1/reports/observability/metrics"), "ADMIN").andExpect(status().isOk());
    }

    @Test
    void unRapportNeLitPasUneAutreAgence() throws Exception {
        as(get("/api/v1/reports/kpi").param("orgId", OTHER), "ADMIN")
                .andExpect(status().isForbidden());
        as(get("/api/v1/reports/observability/metrics").param("orgId", OTHER), "ADMIN")
                .andExpect(status().isForbidden());
        as(get("/api/v1/reports/kpi").param("orgId", ORG), "ADMIN").andExpect(status().isOk());
        as(get("/api/v1/reports/kpi"), "ADMIN").andExpect(status().isOk());
    }

    @Test
    void laPlateformePasseParUnAccesSupport_pasParLeParametre() throws Exception {
        mockMvc.perform(
                        get("/api/v1/reports/observability/metrics")
                                .param("orgId", OTHER)
                                .header("X-Org-Id", ORG)
                                .with(jwtAs(ORG, "super-1", "SUPER_ADMIN")))
                .andExpect(status().isForbidden());
    }
}
