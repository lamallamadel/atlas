package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.oauthapps.OAuthAppRepository;
import com.example.backend.oauthapps.OAuthAppService;
import com.example.backend.oauthapps.OAuthGrantRepository;
import com.example.backend.support.AgencyStates;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** SF-29, lot 3 : connecter un assistant et retirer les accès (EX-MCP-002, 003, 005). */
@BackendE2ETest
class McpConnectionRoutesBackendE2ETest extends McpTestSupport {

    private static final String BASE = "/api/v1/integrations/mcp";
    private static final String ORG = "ORG-MCP-ECRAN";
    private static final String OTHER = "ORG-MCP-ECRAN-B";
    private static final String CLAUDE = "{\"assistant\":\"CLAUDE\",\"transferAccepted\":true}";

    @Autowired private OAuthAppRepository apps;
    @Autowired private OAuthGrantRepository grants;
    @Autowired private AgencyStates states;

    private ResultActions as(
            String org, String sub, String role, MockHttpServletRequestBuilder request)
            throws Exception {
        return mockMvc.perform(
                request.header(TENANT_HEADER, org)
                        .with(asUser(org, sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private long connect() throws Exception {
        return body(
                        as(ORG, "chef", "ADMIN", post(BASE).content(CLAUDE))
                                .andExpect(status().isCreated()))
                .path("id")
                .asLong();
    }

    @Test
    void theAdminConnectsAndEveryMemberSeesWhatToPaste() throws Exception {
        long id = connect();
        as(ORG, "membre-1", "AGENT", get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serverUrl").value(addresses.resource(false)))
                .andExpect(jsonPath("$.connections.length()").value(1))
                .andExpect(jsonPath("$.connections[0].id").value(id))
                .andExpect(jsonPath("$.connections[0].assistant").value("CLAUDE"))
                .andExpect(
                        jsonPath("$.connections[0].clientId")
                                .value(org.hamcrest.Matchers.startsWith("atlas-mcp-")));
        as(OTHER, "chef-b", "ADMIN", get(BASE))
                .andExpect(jsonPath("$.connections.length()").value(0));
        as(ORG, "chef", "ADMIN", post(BASE).content(CLAUDE)).andExpect(status().isConflict());
    }

    @Test
    void connectingNeedsTheTransferAgreement() throws Exception {
        for (String body :
                List.of(
                        "{\"assistant\":\"CLAUDE\"}",
                        "{\"assistant\":\"CLAUDE\",\"transferAccepted\":false}",
                        "{\"transferAccepted\":true}")) {
            as(ORG, "chef", "ADMIN", post(BASE).content(body)).andExpect(status().isBadRequest());
        }
        assertThat(appService.listMcp(ORG)).isEmpty();
    }

    @Test
    void memberCannotCreateNorDelete() throws Exception {
        long id = connect();
        for (String role : List.of("AGENT", "MANAGER")) {
            as(ORG, "m", role, post(BASE).content(CLAUDE)).andExpect(status().isForbidden());
            as(ORG, "m", role, delete(BASE + "/" + id)).andExpect(status().isForbidden());
            as(ORG, "m", role, get(BASE + "/grants")).andExpect(status().isForbidden());
        }
        as(ORG, "compta", "ACCOUNTANT", get(BASE)).andExpect(status().isForbidden());
        as(OTHER, "chef-b", "ADMIN", delete(BASE + "/" + id)).andExpect(status().isNotFound());
        as(ORG, "chef", "ADMIN", delete(BASE + "/" + id)).andExpect(status().isNoContent());
        assertThat(appService.listMcp(ORG)).isEmpty();
    }

    @Test
    void eachMemberRevokesHisOwnAccessAndTheAdminAnyone() throws Exception {
        OAuthApp app = apps.findById(connect()).orElseThrow();
        list(token(app, "membre-1", ALL, "AGENT").build()).andExpect(status().isOk());
        list(token(app, "membre-2", ALL, "AGENT").build()).andExpect(status().isOk());
        Long first = grant(app, "membre-1");
        Long second = grant(app, "membre-2");

        as(ORG, "membre-1", "AGENT", get(BASE + "/grants/mine"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(first));
        as(ORG, "membre-1", "AGENT", delete(BASE + "/grants/mine/" + second))
                .andExpect(status().isNotFound());
        as(ORG, "membre-1", "AGENT", delete(BASE + "/grants/mine/" + first))
                .andExpect(status().isNoContent());
        as(ORG, "chef", "ADMIN", get(BASE + "/grants"))
                .andExpect(jsonPath("$.length()").value(1));

        // Lecture seule : l'agence garde le droit de couper un accès, pas d'en ouvrir un.
        states.readOnly(ORG);
        as(ORG, "chef", "ADMIN", delete(BASE + "/grants/" + second))
                .andExpect(status().isNoContent());
        as(
                        ORG,
                        "chef",
                        "ADMIN",
                        post(BASE)
                                .content(
                                        "{\"assistant\":\"CHATGPT\",\"transferAccepted\":true}"))
                .andExpect(status().isPaymentRequired());
    }

    private Long grant(OAuthApp app, String sub) {
        return grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), sub)
                .orElseThrow()
                .getId();
    }

    /** Les autorisations des applications tierces se retirent sur leur propre écran. */
    @Test
    void thirdPartyApplicationsStayOut() throws Exception {
        OAuthApp crm =
                appService
                        .create(
                                ORG,
                                new OAuthAppService.AppRequest(
                                        "CRM",
                                        null,
                                        List.of("https://crm.example.com/retour"),
                                        List.of("annonces.read"),
                                        true,
                                        null))
                        .app();
        send(
                get("/api/public/v1/annonces"),
                token(crm, "membre-1", "openid annonces.read", "AGENT").build())
                .andExpect(status().isOk());
        Long id = grant(crm, "membre-1");
        as(ORG, "membre-1", "AGENT", get(BASE + "/grants/mine"))
                .andExpect(jsonPath("$.length()").value(0));
        as(ORG, "membre-1", "AGENT", delete(BASE + "/grants/mine/" + id))
                .andExpect(status().isNotFound());
        as(ORG, "chef", "ADMIN", delete(BASE + "/" + crm.getId())).andExpect(status().isNotFound());
    }

    @Test
    void theModuleClosesTheScreen() throws Exception {
        // Agence à part : l'état d'un module est gardé en cache au-delà du test.
        states.moduleOff("ORG-MCP-COUPE", Feature.ADDON_MCP);
        as("ORG-MCP-COUPE", "chef", "ADMIN", get(BASE)).andExpect(status().isForbidden());
    }

    /** EX-MCP-005 : couper l'accès aux données ne dépend jamais d'un paiement. */
    @Test
    void aReadOnlyAgencyStillCutsAnAssistant() throws Exception {
        long id = connect();
        states.readOnly(ORG);
        as(ORG, "chef", "ADMIN", delete(BASE + "/" + id)).andExpect(status().isNoContent());
        assertThat(appService.listMcp(ORG)).isEmpty();
    }
}
