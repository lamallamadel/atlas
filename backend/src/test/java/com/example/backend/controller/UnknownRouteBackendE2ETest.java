package com.example.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;

/** Trouvé par un parcours Playwright (lot T3) : une adresse d'API inconnue répondait 500. */
@BackendE2ETest
class UnknownRouteBackendE2ETest extends BaseBackendE2ETest {

    @Test
    void unknownApiPathIsNotFound_notAServerError() throws Exception {
        mockMvc.perform(
                        get("/api/v1/dossiers/1/n-existe-pas")
                                .header(TENANT_HEADER, "ORG-UNKNOWN-ROUTE")
                                .with(asUser("ORG-UNKNOWN-ROUTE", "agent-x", "AGENT")))
                .andExpect(status().isNotFound());
    }
}
