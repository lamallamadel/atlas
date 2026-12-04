package com.example.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : réglages d'agence ({@code /api/v1/organization-settings}, {@code
 * /api/v1/admin/organization/settings}) et préférences utilisateur ({@code
 * /api/v1/user-preferences/{userId}}). Failles trouvées par le balayage d'isolation : un
 * administrateur d'agence lisait et modifiait les réglages et quotas des autres agences, et
 * relevait ses propres quotas ; un agent modifiait les préférences d'un collègue.
 */
@BackendE2ETest
class SettingsAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "REGL-A";
    private static final String OTHER = "REGL-B";
    private static final String QUOTAS =
            "{\"maxUsers\":3,\"maxDossiers\":500,\"maxStorage\":1024,\"maxAnnonces\":50,\"rateLimitTier\":\"STANDARD\"}";
    private static final String BRANDING = "{\"companyName\":\"Agence du Port\"}";

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private void platformCreatesSettings(String org) throws Exception {
        as(
                        post("/api/v1/organization-settings/" + org)
                                .content("{\"quotas\":" + QUOTAS + "}"),
                        org,
                        "atlas",
                        "SUPER_ADMIN")
                .andExpect(status().isCreated());
    }

    @Test
    void agencyAdminManagesItsOwnBranding_notItsQuotas() throws Exception {
        platformCreatesSettings(ORG);
        as(
                        put("/api/v1/organization-settings/" + ORG + "/branding").content(BRANDING),
                        ORG,
                        "dir",
                        "ADMIN")
                .andExpect(status().isOk());
        as(get("/api/v1/organization-settings/" + ORG + "/branding"), ORG, "dir", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.companyName").value("Agence du Port"));

        String raised = QUOTAS.replace("\"maxUsers\":3", "\"maxUsers\":300");
        as(
                        put("/api/v1/organization-settings/" + ORG + "/quotas").content(raised),
                        ORG,
                        "dir",
                        "ADMIN")
                .andExpect(status().isForbidden());
        as(
                        put("/api/v1/admin/organization/settings")
                                .content("{\"quotas\":" + raised + "}"),
                        ORG,
                        "dir",
                        "ADMIN")
                .andExpect(status().isForbidden());
        as(
                        put("/api/v1/organization-settings/" + ORG)
                                .content("{\"quotas\":" + raised + "}"),
                        ORG,
                        "dir",
                        "ADMIN")
                .andExpect(status().isForbidden());
        as(get("/api/v1/organization-settings/" + ORG + "/quotas"), ORG, "dir", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maxUsers").value(3));
    }

    @Test
    void anotherAgencysSettingsAreOutOfReach() throws Exception {
        platformCreatesSettings(ORG);
        as(get("/api/v1/organization-settings/" + ORG + "/quotas"), OTHER, "pirate", "ADMIN")
                .andExpect(status().isNotFound());
        as(get("/api/v1/organization-settings/" + ORG + "/branding"), OTHER, "pirate", "ADMIN")
                .andExpect(status().isNotFound());
        as(
                        put("/api/v1/organization-settings/" + ORG + "/branding").content(BRANDING),
                        OTHER,
                        "pirate",
                        "ADMIN")
                .andExpect(status().isNotFound());
        as(
                        put("/api/v1/organization-settings/" + ORG + "/workflow").content("{}"),
                        OTHER,
                        "pirate",
                        "ADMIN")
                .andExpect(status().isNotFound());
        // La plateforme, elle, lit les réglages d'une agence.
        as(get("/api/v1/organization-settings/" + ORG + "/quotas"), OTHER, "atlas", "SUPER_ADMIN")
                .andExpect(status().isOk());
    }

    @Test
    void preferencesBelongToTheirUser() throws Exception {
        as(get("/api/v1/user-preferences/agent-a"), ORG, "agent-a", "AGENT")
                .andExpect(status().isOk());
        as(
                        put("/api/v1/user-preferences/agent-a/dashboard-layout")
                                .content("{\"widgets\":[]}"),
                        ORG,
                        "agent-a",
                        "AGENT")
                .andExpect(status().isOk());

        as(get("/api/v1/user-preferences/agent-a"), ORG, "agent-b", "AGENT")
                .andExpect(status().isForbidden());
        as(
                        put("/api/v1/user-preferences/agent-a/dashboard-layout")
                                .content("{\"widgets\":[]}"),
                        ORG,
                        "agent-b",
                        "AGENT")
                .andExpect(status().isForbidden());
        as(get("/api/v1/user-preferences/agent-a"), ORG, "chef", "MANAGER")
                .andExpect(status().isForbidden());

        // L'administrateur de l'agence garde la main (modèles de tableau de bord par rôle).
        as(get("/api/v1/user-preferences/agent-a"), ORG, "dir", "ADMIN").andExpect(status().isOk());
    }
}
