package com.example.backend.dossier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : statut d'un dossier par l'API v2 ({@code PATCH /api/v2/dossiers/{id}/status}, mêmes
 * règles que la v1), recalcul des acquéreurs d'une annonce et agent IA. Une question à l'agent IA
 * est une lecture : permise à une agence en lecture seule.
 */
@BackendE2ETest
class DossierAndAiActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-V2AI-A";
    private static final String B = "ORG-V2AI-B";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private long dossier(String org, String agent) throws Exception {
        return objectMapper
                .readTree(
                        send(
                                        as(post("/api/v1/dossiers"), org, agent, "AGENT"),
                                        Map.of(
                                                "leadName", "Client v2",
                                                "leadPhone", "+212600007001",
                                                "caseType", "CRM_LEAD_BUY"))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get("id")
                .asLong();
    }

    private String statusCode(long id) {
        entityManager.flush();
        return jdbc.queryForObject(
                "SELECT status_code FROM dossier WHERE id = ?", String.class, id);
    }

    @Test
    void theV2StatusRouteFollowsTheWorkflowLikeV1() throws Exception {
        long id = dossier(A, "nadia");
        String path = "/api/v2/dossiers/" + id + "/status";

        send(as(patch(path), A, "nadia", "AGENT"), Map.of("statusCode", "CRM_QUALIFYING"))
                .andExpect(status().isOk());
        assertThat(statusCode(id)).isEqualTo("CRM_QUALIFYING");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM dossier_status_history WHERE dossier_id = ?",
                                Integer.class,
                                id))
                .isEqualTo(2);

        send(as(patch(path), A, "nadia", "AGENT"), Map.of("statusCode", "STATUT_INVENTE"))
                .andExpect(status().is4xxClientError());
        send(as(patch(path), A, "nadia", "AGENT"), Map.of()).andExpect(status().isBadRequest());
        entityManager.clear();
        send(as(patch(path), B, "x", "ADMIN"), Map.of("statusCode", "CRM_LOST"))
                .andExpect(status().isNotFound());
        assertThat(statusCode(id)).isEqualTo("CRM_QUALIFYING");

        agencies.readOnly(A);
        send(as(patch(path), A, "nadia", "AGENT"), Map.of("statusCode", "CRM_LOST"))
                .andExpect(status().isPaymentRequired());
        assertThat(statusCode(id)).isEqualTo("CRM_QUALIFYING");
    }

    @Test
    void buyerMatchesAreRecomputedOnlyForTheAgencysListings() throws Exception {
        Annonce annonce =
                data.annonceBuilder()
                        .withOrgId(A)
                        .withTitle("Appartement")
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        entityManager.flush();
        entityManager.clear();
        String path = "/api/v1/annonces/" + annonce.getId() + "/buyer-matches/refresh";

        int status =
                mockMvc.perform(as(post(path), A, "nadia", "AGENT"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(status).as("calculé, ou service de rapprochement indisponible").isIn(200, 503);

        mockMvc.perform(as(post(path), B, "x", "ADMIN")).andExpect(status().isNotFound());
        mockMvc.perform(as(post(path), A, "proprio", "OWNER")).andExpect(status().isForbidden());
    }

    @Test
    void theAiAgentAnswersMembersOnlyAndStaysOpenInReadOnly() throws Exception {
        send(as(post("/api/ai/agent"), A, "nadia", "AGENT"), Map.of("query", "Mes visites demain"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").exists());
        send(as(post("/api/ai/agent"), A, "nadia", "AGENT"), Map.of("query", ""))
                .andExpect(status().isBadRequest());
        send(as(post("/api/ai/agent"), A, "nadia", "AGENT"), Map.of("query", "x".repeat(501)))
                .andExpect(status().isBadRequest());
        send(as(post("/api/ai/agent"), A, "proprio", "OWNER"), Map.of("query", "Bonjour"))
                .andExpect(status().isForbidden());

        agencies.readOnly(A);
        send(as(post("/api/ai/agent"), A, "nadia", "AGENT"), Map.of("query", "Mes visites demain"))
                .andExpect(status().isOk());
        int embed =
                send(
                                as(post("/api/v1/analytics/metabase/embed"), A, "nadia", "AGENT"),
                                Map.of("dashboardId", "3"))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(embed)
                .as("lecture d'un tableau : pas bloquée par l'abonnement")
                .isNotEqualTo(402);
    }
}
