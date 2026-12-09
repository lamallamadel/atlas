package com.example.backend.calendar;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;

/** Sans identifiants OAuth de la plateforme, aucun agenda n'est proposé ni connectable. */
@BackendE2ETest
class CalendarNotConfiguredBackendE2ETest extends BaseBackendE2ETest {

    @Test
    void nothingIsOfferedWithoutThePlatformsOAuthClient() throws Exception {
        mockMvc.perform(
                        get("/api/v1/calendar")
                                .header(TENANT_HEADER, "ORG-AG")
                                .with(asUser("ORG-AG", "a1", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableProviders").isEmpty());
        mockMvc.perform(
                        post("/api/v1/calendar/connect/google")
                                .header(TENANT_HEADER, "ORG-AG")
                                .with(asUser("ORG-AG", "a1", "AGENT")))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        org.hamcrest.Matchers.startsWith(
                                                "PROVIDER_NOT_CONFIGURED")));
        mockMvc.perform(
                        post("/api/v1/calendar/sync")
                                .header(TENANT_HEADER, "ORG-AG")
                                .with(asUser("ORG-AG", "a1", "AGENT")))
                .andExpect(status().isNotFound());
        // Propriétaire particulier : pas d'agenda d'agence.
        mockMvc.perform(
                        get("/api/v1/calendar")
                                .header(TENANT_HEADER, "ORG-AG")
                                .with(asUser("ORG-AG", "o1", "OWNER")))
                .andExpect(status().isForbidden());
    }
}
