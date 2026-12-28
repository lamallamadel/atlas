package com.example.backend.dossier;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * Trouvé par le parcours Playwright 2 (lot T3) : un lead se perdait sans que l'écran demande la
 * raison (proposée seulement au pipeline B2B), alors que « Dossiers gagnés et perdus » la compte.
 */
@BackendE2ETest
class DossierLossReasonBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-LOSS-REASON";

    private long lead() throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/dossiers")
                                        .header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, "agent-loss", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"leadName\":\"Perte\",\"leadPhone\":\"+212600009902\","
                                                        + "\"caseType\":\"CRM_LEAD_BUY\"}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).path("id").asLong();
    }

    @Test
    void lostTransitionOffersTheAgencyReasons_andKeepsTheChosenOne() throws Exception {
        long id = lead();
        mockMvc.perform(
                        get("/api/v1/dossiers/" + id + "/transitions")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                        "$.transitions[?(@.statusCode=='CRM_CLOSED_LOST')].reasons[0].code")
                                .exists())
                .andExpect(
                        jsonPath("$.transitions[?(@.statusCode=='CRM_QUALIFYING')].reasons[0]")
                                .doesNotExist());

        mockMvc.perform(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":\"INVENTEE\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":\"PRICE_TOO_HIGH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusCode").value("CRM_CLOSED_LOST"))
                .andExpect(jsonPath("$.lossReason").value("PRICE_TOO_HIGH"));
    }

    @Test
    void lostWithoutAReasonIsRefused_likeOnScreen() throws Exception {
        long id = lead();
        mockMvc.perform(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"statusCode\":\"CRM_CLOSED_LOST\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post("/api/v1/dossiers/bulk-assign")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"ids\":[" + id + "],\"status\":\"LOST\"}"))
                .andExpect(jsonPath("$.successCount").value(0));
        mockMvc.perform(
                        get("/api/v1/dossiers/" + id)
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-loss", "AGENT")))
                .andExpect(jsonPath("$.statusCode").value("CRM_NEW"));
    }
}
