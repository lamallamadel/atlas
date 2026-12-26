package com.example.backend.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entitlement.Feature;
import com.example.backend.service.MetabaseDashboardService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : réglages d'agence (intégrations, horaires de visite), rapports programmés, rapport
 * personnalisé et tableaux Metabase intégrés.
 */
@BackendE2ETest
@TestPropertySource(
        properties = "metabase.secret-key=secret-de-test-metabase-assez-long-0123456789")
class AgencySettingsAndReportsActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-SETREP-A";
    private static final String B = "ORG-SETREP-B";

    @MockitoBean private TeamDirectoryService team;
    @Autowired private AgencyStates agencies;
    @Autowired private MetabaseDashboardService metabase;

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

    // --- intégrations ----------------------------------------------------------------------

    @Test
    void anIntegrationTestNeverClaimsAConnectionItDidNotMake() throws Exception {
        String test = "/api/v1/admin/organization/settings/integrations/test";
        send(
                        as(post(test), A, "ADMIN"),
                        Map.of(
                                "providerType",
                                "whatsapp",
                                "credentials",
                                Map.of("accessToken", "faux", "phoneNumberId", "123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false));
        send(
                        as(post(test), A, "ADMIN"),
                        Map.of(
                                "providerType", "email",
                                "credentials", Map.of("apiKey", "cle"),
                                "config", Map.of("provider", "sendgrid")))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(
                        jsonPath("$.message")
                                .value(org.hamcrest.Matchers.containsString("NOT_VERIFIED")));
        send(as(post(test), A, "MANAGER"), Map.of("providerType", "sms", "credentials", Map.of()))
                .andExpect(status().isForbidden());
        send(as(post(test), A, "ADMIN"), Map.of("providerType", "sms"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void integrationSettingsAreTheAgencysOwn() throws Exception {
        Map<String, Object> body = Map.of("email", Map.of("enabled", true));
        send(as(put("/api/v1/organization-settings/" + A + "/integrations"), A, "ADMIN"), body)
                .andExpect(status().isOk());
        send(as(put("/api/v1/organization-settings/" + A + "/integrations"), B, "ADMIN"), body)
                .andExpect(status().isNotFound());
        send(as(put("/api/v1/organization-settings/" + A + "/integrations"), A, "MANAGER"), body)
                .andExpect(status().isForbidden());
    }

    // --- horaires de visite ----------------------------------------------------------------

    private static Map<String, Object> hours(int slot) {
        return Map.of(
                "enabled",
                true,
                "days",
                List.of(1, 2, 3),
                "start",
                "09:00",
                "end",
                "12:00",
                "slotMinutes",
                slot,
                "minNoticeHours",
                2,
                "horizonDays",
                10);
    }

    @Test
    void theManagerSetsTheVisitHoursOfItsAgency() throws Exception {
        send(as(put("/api/v1/visits/settings"), A, "MANAGER"), hours(60))
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/visits/settings"), A, "AGENT"))
                .andExpect(jsonPath("$.slotMinutes").value(60))
                .andExpect(jsonPath("$.enabled").value(true));
        mockMvc.perform(as(get("/api/v1/visits/settings"), B, "AGENT"))
                .andExpect(jsonPath("$.enabled").value(false));

        send(as(put("/api/v1/visits/settings"), A, "MANAGER"), hours(7))
                .andExpect(status().isBadRequest());
        send(as(put("/api/v1/visits/settings"), A, "AGENT"), hours(45))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/visits/settings"), A, "AGENT"))
                .andExpect(jsonPath("$.slotMinutes").value(60));

        agencies.readOnly(A);
        send(as(put("/api/v1/visits/settings"), A, "MANAGER"), hours(45))
                .andExpect(status().isPaymentRequired());
        agencies.active(A);
        agencies.moduleOff(A, Feature.MODULE_VISIT_BOOKING);
        try {
            send(as(put("/api/v1/visits/settings"), A, "MANAGER"), hours(45))
                    .andExpect(status().isForbidden());
        } finally {
            agencies.moduleOn(A, Feature.MODULE_VISIT_BOOKING);
        }
    }

    // --- rapports programmés -------------------------------------------------------------

    private static Map<String, Object> schedule(String name) {
        return Map.of(
                "name", name,
                "frequency", "WEEKLY",
                "recipients", List.of("u-direction"),
                "dayOfWeek", "MONDAY",
                "hour", 8);
    }

    @Test
    void aScheduledReportIsChangedOrRemovedOnlyByItsAgency() throws Exception {
        when(team.team(A))
                .thenReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(
                                                "u-direction",
                                                "Direction",
                                                "direction@agence.ma",
                                                "MANAGER",
                                                true)),
                                true));
        long id =
                json(send(as(post("/api/v1/scheduled-reports"), A, "MANAGER"), schedule("Hebdo"))
                                .andExpect(status().is2xxSuccessful()))
                        .get("id")
                        .asLong();
        String path = "/api/v1/scheduled-reports/" + id;

        send(as(put(path), A, "MANAGER"), schedule("Hebdo direction"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Hebdo direction"));
        send(as(put(path), B, "ADMIN"), schedule("Pris")).andExpect(status().isNotFound());
        mockMvc.perform(as(delete(path), B, "ADMIN")).andExpect(status().isNotFound());
        mockMvc.perform(as(post(path + "/run"), B, "ADMIN")).andExpect(status().isNotFound());
        mockMvc.perform(as(post(path + "/run"), A, "AGENT")).andExpect(status().isForbidden());
        send(as(put("/api/v1/scheduled-reports/999999"), A, "MANAGER"), schedule("x"))
                .andExpect(status().isNotFound());
        send(as(put(path), A, "AGENT"), schedule("Agent")).andExpect(status().isForbidden());
        send(as(put(path), A, "MANAGER"), Map.of("name", "Sans le reste"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(as(delete(path), A, "ADMIN")).andExpect(status().isNoContent());
        mockMvc.perform(as(get(path), A, "ADMIN")).andExpect(status().isNotFound());
    }

    // --- rapport personnalisé ------------------------------------------------------------

    @Test
    void theCustomReportNeverReturnsInventedFigures() throws Exception {
        send(
                        as(post("/api/v1/reports/custom"), A, "MANAGER"),
                        Map.of("dimensions", List.of("status"), "metrics", List.of("dossierCount")))
                .andExpect(status().isNotImplemented())
                .andExpect(jsonPath("$.results").doesNotExist());
    }

    // --- Metabase ------------------------------------------------------------------------

    private static JsonNode payload(String token) throws Exception {
        String body = token.split("\\.")[1];
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8));
    }

    @Test
    void anEmbeddedDashboardIsSignedForTheAgencyAndExpiresSoon() throws Exception {
        JsonNode r =
                json(
                        send(
                                        as(post("/api/v1/analytics/metabase/embed"), A, "AGENT"),
                                        Map.of(
                                                "dashboardId",
                                                "3",
                                                "params",
                                                Map.of("org_id", B),
                                                "expirationMinutes",
                                                5_000_000))
                                .andExpect(status().isOk()));
        JsonNode claims = payload(r.get("token").asText());
        assertThat(claims.at("/params/org_id").asText()).isEqualTo(A);
        assertThat(claims.get("exp").asLong())
                .as("lien court, quel que soit ce que demande le client")
                .isLessThanOrEqualTo(Instant.now().plusSeconds(3600 + 5).getEpochSecond());

        JsonNode q =
                json(
                        send(
                                        as(
                                                post("/api/v1/analytics/metabase/question/7/embed"),
                                                A,
                                                "AGENT"),
                                        Map.of("org_id", B))
                                .andExpect(status().isOk()));
        assertThat(payload(q.get("token").asText()).at("/params/org_id").asText()).isEqualTo(A);

        send(as(post("/api/v1/analytics/metabase/embed"), A, "AGENT"), Map.of())
                .andExpect(status().isBadRequest());
        send(as(post("/api/v1/analytics/metabase/question/abc/embed"), A, "AGENT"), Map.of())
                .andExpect(status().isBadRequest());
    }

    @Test
    void withoutAMetabaseSecretNoTokenIsSigned() throws Exception {
        Object secret = ReflectionTestUtils.getField(metabase, "metabaseSecretKey");
        ReflectionTestUtils.setField(metabase, "metabaseSecretKey", "your-secret-key-here");
        try {
            send(
                            as(post("/api/v1/analytics/metabase/embed"), A, "AGENT"),
                            Map.of("dashboardId", "3"))
                    .andExpect(status().isServiceUnavailable());
        } finally {
            ReflectionTestUtils.setField(metabase, "metabaseSecretKey", secret);
        }
    }
}
