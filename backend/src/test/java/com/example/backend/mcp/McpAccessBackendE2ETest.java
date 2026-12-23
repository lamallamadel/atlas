package com.example.backend.mcp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.oauthapps.OAuthApp;
import com.example.backend.oauthapps.OAuthAppRepository;
import com.example.backend.oauthapps.OAuthAppService;
import com.example.backend.oauthapps.OAuthGrant;
import com.example.backend.oauthapps.OAuthGrantRepository;
import com.example.backend.oauthapps.OAuthGrantService;
import com.example.backend.oauthapps.OAuthScope;
import com.example.backend.repository.ApiUsageRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.util.TenantContext;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;

/** SF-29, lot 1 : qui entre sur le serveur MCP d'une agence (EX-MCP-001 à 005, R-MCP-02). */
@BackendE2ETest
class McpAccessBackendE2ETest extends McpTestSupport {

    private static final String ORG = "ORG-MCP-ACCES";

    @Autowired private OAuthGrantRepository grants;
    @Autowired private OAuthGrantService grantService;
    @Autowired private OAuthAppRepository apps;
    @Autowired private AgencyStates states;
    @Autowired private OrganizationRepository organizations;
    @Autowired private ApiUsageRepository usage;

    private OAuthApp app;

    @BeforeEach
    void connect() {
        app = claude(ORG);
    }

    private void refused(Jwt token, int status, String code) throws Exception {
        list(token).andExpect(status().is(status)).andExpect(jsonPath("$.error").value(code));
    }

    @Test
    void withoutATokenTheAssistantLearnsWhereToConnect() throws Exception {
        list(null)
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        org.hamcrest.Matchers.allOf(
                                                org.hamcrest.Matchers.startsWith(
                                                        "Bearer resource_metadata=\""
                                                                + addresses.resource(false)
                                                                + "/.well-known/oauth-protected-resource\""),
                                                org.hamcrest.Matchers.containsString(
                                                        "dossiers.read"))));
        // Jeton illisible : même adresse, pour que l'assistant propose de se reconnecter.
        mockMvc.perform(
                        rpc(MCP, "tools/list", "{}").header("Authorization", "Bearer pas-un-jeton"))
                .andExpect(status().isUnauthorized())
                .andExpect(
                        header().string(
                                        "WWW-Authenticate",
                                        org.hamcrest.Matchers.containsString(
                                                "resource_metadata=")));
    }

    @Test
    void theMetadataIsPublic() throws Exception {
        mockMvc.perform(get(MCP + "/.well-known/oauth-protected-resource"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value(addresses.resource(false)))
                .andExpect(jsonPath("$.authorization_servers.length()").value(1))
                .andExpect(
                        jsonPath("$.scopes_supported")
                                .value(
                                        org.hamcrest.Matchers.hasItems(
                                                "dossiers.read", "tasks.write", "offline_access")))
                .andExpect(
                        jsonPath("$.scopes_supported")
                                .value(
                                        org.hamcrest.Matchers.not(
                                                org.hamcrest.Matchers.hasItem("webhooks.manage"))));
    }

    @Test
    void aMemberEnters_andOnlyPostExists() throws Exception {
        list(agent(app)).andExpect(status().isOk()).andExpect(jsonPath("$.result.tools").isArray());
        send(get(MCP), agent(app)).andExpect(status().isMethodNotAllowed());
        send(delete(MCP), agent(app)).andExpect(status().isMethodNotAllowed());

        OAuthGrant grant =
                grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), "membre-1")
                        .orElseThrow();
        assertThat(grant.getOrgId()).isEqualTo(ORG);
        assertThat(usage.findAll())
                .filteredOn(u -> app.getId().equals(u.getOauthAppId()))
                .extracting(u -> u.getEndpoint())
                .containsExactly("POST /api/public/mcp");
        assertThat(TenantContext.getOrgId()).isNull();
    }

    @Test
    void anotherKindOfTokenNeverEnters() throws Exception {
        OAuthApp crm =
                appService
                        .create(
                                ORG,
                                new OAuthAppService.AppRequest(
                                        "CRM",
                                        null,
                                        List.of("https://crm.example.com/retour"),
                                        List.of("dossiers.read")))
                        .app();
        refused(agent(crm), 401, "TOKEN_INVALID");
        // Jeton de l'écran Atlas.
        refused(
                token(app, "membre-1", ALL, "AGENT").claim("azp", "atlas-frontend").build(),
                401,
                "TOKEN_INVALID");
        refused(
                token(app, "membre-1", ALL, "AGENT")
                        .audience(List.of("https://ailleurs.example/mcp"))
                        .build(),
                401,
                "TOKEN_INVALID");
        refused(
                token(app, "membre-1", ALL, "AGENT").claims(c -> c.remove("aud")).build(),
                401,
                "TOKEN_INVALID");
        refused(
                token(app, "sa", ALL, "ADMIN")
                        .claim("preferred_username", "service-account-" + app.getClientId())
                        .build(),
                401,
                "OAUTH_TOKEN_INVALID");
        // Le client de la plateforme n'est celui d'aucune agence.
        refused(
                token(app, "x", ALL, "SUPER_ADMIN").claim("azp", "atlas-mcp-platform").build(),
                401,
                "OAUTH_APP_INACTIVE");
        // Une clé d'API ne sert pas ici.
        mockMvc.perform(rpc(MCP, "tools/list", "{}").header("X-API-Key", "atlas_x"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void anAssistantTokenOpensNothingElse() throws Exception {
        Jwt admin = token(app, "membre-1", ALL, "ADMIN").build();
        for (String path :
                List.of("/api/v1/dossiers", "/api/v1/me", "/api/v1/owner/mandate-requests")) {
            send(get(path).header(TENANT_HEADER, ORG), admin).andExpect(status().isForbidden());
        }
        send(get("/api/public/v1/annonces"), admin).andExpect(status().isUnauthorized());
        send(
                        post("/api/v1/tasks")
                                .header(TENANT_HEADER, ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"),
                        admin)
                .andExpect(status().isForbidden());
    }

    @Test
    void deletingTheConnectionCutsRunningTokens() throws Exception {
        Jwt token = agent(app);
        list(token).andExpect(status().isOk());
        appService.deleteMcp(ORG, app.getId());
        refused(token, 401, "OAUTH_APP_INACTIVE");
    }

    /** Un membre désactivé perd ses accords : son jeton encore valable ne sert plus. */
    @Test
    void aMemberWhoLeftIsRefusedAtOnce() throws Exception {
        Jwt before =
                token(app, "membre-1", ALL, "AGENT")
                        .issuedAt(Instant.now().minusSeconds(60))
                        .build();
        list(before).andExpect(status().isOk());
        assertThat(grantService.revokeMember(ORG, "membre-1")).isEqualTo(1);
        refused(before, 401, "OAUTH_GRANT_REVOKED");
        list(token(app, "membre-2", ALL, "AGENT").build()).andExpect(status().isOk());
    }

    @Test
    void onlyAgencyMembersOfThisAgencyEnter() throws Exception {
        for (String role : List.of("ACCOUNTANT", "OWNER", "MODERATOR")) {
            refused(token(app, "autre", ALL, role).build(), 403, "OAUTH_ROLE_REFUSED");
        }
        refused(
                token(app, "autre", ALL, "AGENT").claim("org_id", "ORG-MCP-AUTRE").build(),
                403,
                "OAUTH_APP_OTHER_AGENCY");
        // Un X-Org-Id envoyé par le client n'a aucun effet.
        send(rpc(MCP, "tools/list", "{}").header(TENANT_HEADER, "ORG-MCP-AUTRE"), agent(app))
                .andExpect(status().isOk());
    }

    @Test
    void theModuleAndTheSuspensionCloseTheDoor() throws Exception {
        states.agency(ORG);
        states.moduleOff(ORG, Feature.ADDON_MCP);
        assertThat(body(list(agent(app)).andExpect(status().isForbidden())).toString())
                .contains("FEATURE_DISABLED");
        states.moduleOn(ORG, Feature.ADDON_MCP);
        list(agent(app)).andExpect(status().isOk());

        var org = organizations.findByOrgId(ORG).orElseThrow();
        org.setSuspendedAt(LocalDateTime.now());
        organizations.saveAndFlush(org);
        assertThat(body(list(agent(app)).andExpect(status().isForbidden())).toString())
                .contains("ORG_SUSPENDED");
    }

    @Test
    void theLimitIsPerMember() throws Exception {
        Jwt busy = token(app, "membre-presse", ALL, "AGENT").build();
        for (int i = 0; i < 60; i++) {
            send(rpc(MCP, "ping", "{}"), busy).andExpect(status().isOk());
        }
        send(rpc(MCP, "ping", "{}"), busy)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        send(rpc(MCP, "ping", "{}"), agent(app)).andExpect(status().isOk());
    }

    /** Un membre qui accorde davantage n'est pas bloqué par son premier accord. */
    @Test
    void aWiderConsentWidensTheGrant() throws Exception {
        list(token(app, "membre-1", "openid dossiers.read", "AGENT").build());
        assertThat(toolNames(agent(app))).contains("chercher_biens", "agenda");
        assertThat(
                        grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), "membre-1")
                                .orElseThrow()
                                .scopeSet())
                .contains(OAuthScope.ANNONCES_READ)
                .doesNotContain(OAuthScope.WEBHOOKS_MANAGE);
    }

    /** Un appel arrêté par la limite n'atteint pas TenantFilter : l'agence ne reste pas pour autant. */
    @Test
    void theAgencyNeverStaysOnTheThreadAfterARefusedCall() throws Exception {
        Jwt member = token(claude("ORG-MCP-LIMITE"), "pressee", ALL, "AGENT").build();
        int last = 200;
        for (int i = 0; i < 70 && last != 429; i++) {
            com.example.backend.util.TenantContext.clear();
            last = send(rpc(MCP, "ping", "{}"), member).andReturn().getResponse().getStatus();
        }
        assertThat(last).isEqualTo(429);
        assertThat(com.example.backend.util.TenantContext.getOrgId()).isNull();
    }
}
