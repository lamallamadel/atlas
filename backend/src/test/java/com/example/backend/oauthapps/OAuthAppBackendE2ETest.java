package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-28, lot 4.1 : l'administrateur déclare les applications privées de son agence, dont le client
 * OAuth vit dans le serveur d'autorisation (ici l'annuaire factice) ; le secret n'est montré qu'une
 * fois (EX-OAU-001 à 004, R-OAU-02).
 */
@BackendE2ETest
class OAuthAppBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-OAUTH-A";
    private static final String OTHER = "ORG-OAUTH-B";
    private static final String APPS = "/api/v1/developer/oauth-apps";

    @Autowired private MockOAuthClientDirectory directory;
    @Autowired private OAuthAppRepository apps;
    @Autowired private OAuthGrantRepository grants;
    @Autowired private AgencyStates agencies;

    private ResultActions as(MockHttpServletRequestBuilder req, String org, String role)
            throws Exception {
        return mockMvc.perform(req.header("X-Org-Id", org).with(asUser(org, "u-" + role, role)));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder req, Object body)
            throws Exception {
        return req.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private static org.springframework.test.web.servlet.ResultMatcher detail(
            org.hamcrest.Matcher<String> matcher) {
        return jsonPath("$.detail").value(matcher);
    }

    private static Map<String, Object> read(String uri) {
        return body(List.of(uri), List.of("dossiers.read"));
    }

    private static Map<String, Object> body(List<String> uris, List<String> scopes) {
        return Map.of(
                "name", "Mon CRM",
                "description", "Synchronise les leads",
                "redirectUris", uris,
                "scopes", scopes);
    }

    private JsonNode create(String org) throws Exception {
        String answer =
                as(
                                json(
                                        post(APPS),
                                        body(
                                                List.of("https://crm.example.com/oauth/retour"),
                                                List.of(
                                                        "dossiers.read",
                                                        "dossiers.write",
                                                        "offline_access"))),
                                org,
                                "ADMIN")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(answer);
    }

    @Test
    void theAdminCreatesAnApp_theSecretIsShownOnce_andTheClientIsMadeInTheDirectory()
            throws Exception {
        JsonNode created = create(ORG);
        String clientId = created.at("/app/clientId").asText();
        String secret = created.get("clientSecret").asText();
        assertThat(clientId).startsWith("atlas-app-");
        assertThat(secret).hasSizeGreaterThanOrEqualTo(32);
        assertThat(created.at("/app/scopes/0/label").asText())
                .isEqualTo("Lire et chercher vos dossiers");

        OAuthClientDirectory.ClientSpec spec = directory.get(clientId);
        assertThat(spec.orgId()).isEqualTo(ORG);
        assertThat(spec.redirectUris()).containsExactly("https://crm.example.com/oauth/retour");
        assertThat(spec.scopes())
                .containsExactly(
                        OAuthScope.DOSSIERS_READ,
                        OAuthScope.DOSSIERS_WRITE,
                        OAuthScope.OFFLINE_ACCESS);

        String list =
                as(get(APPS), ORG, "ADMIN")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].clientId").value(clientId))
                        .andExpect(jsonPath("$[0].activeGrants").value(0))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(list).doesNotContain(secret).doesNotContain("clientSecret");

        as(get(APPS + "/scopes"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(OAuthScope.values().length));
    }

    @Test
    void redirectAddressesAndScopesAreChecked() throws Exception {
        for (String uri :
                List.of(
                        "http://crm.example.com/retour",
                        "https://*.example.com/retour",
                        "https://crm.example.com/retour#fin",
                        "https://user:pw@crm.example.com/retour",
                        "crm.example.com/retour")) {
            as(json(post(APPS), read(uri)), ORG, "ADMIN")
                    .andExpect(status().isBadRequest())
                    .andExpect(detail(startsWith("OAUTH_REDIRECT_URI")));
        }
        as(
                        json(
                                post(APPS),
                                read("http://localhost:8765/cb")),
                        ORG,
                        "ADMIN")
                .andExpect(status().isCreated());
        as(
                        json(
                                post(APPS),
                                body(List.of("https://crm.example.com/cb"), List.of("admin.all"))),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest())
                .andExpect(detail(startsWith("OAUTH_SCOPE_UNKNOWN")));
        as(
                        json(
                                post(APPS),
                                body(
                                        List.of("https://crm.example.com/cb"),
                                        List.of("offline_access"))),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest())
                .andExpect(detail(startsWith("OAUTH_SCOPE_REQUIRED")));
    }

    @Test
    void onlyTheAdminOfTheAgencyManagesItsApps() throws Exception {
        long id = create(ORG).at("/app/id").asLong();
        for (String role : List.of("MANAGER", "AGENT", "ACCOUNTANT")) {
            as(get(APPS), ORG, role).andExpect(status().isForbidden());
            as(json(post(APPS), read("https://a.example.com/cb")), ORG, role)
                    .andExpect(status().isForbidden());
        }
        as(get(APPS), OTHER, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        as(
                        json(
                                patch(APPS + "/" + id),
                                read("https://x.example.com/cb")),
                        OTHER,
                        "ADMIN")
                .andExpect(status().isNotFound());
        as(post(APPS + "/" + id + "/secret"), OTHER, "ADMIN").andExpect(status().isNotFound());
        as(delete(APPS + "/" + id), OTHER, "ADMIN").andExpect(status().isNotFound());
        assertThat(apps.findById(id).orElseThrow().getStatus()).isEqualTo(OAuthAppStatus.ACTIVE);
    }

    @Test
    void narrowingTheScopes_narrowsTheGrants_andANewSecretReplacesTheOldOne() throws Exception {
        JsonNode created = create(ORG);
        long id = created.at("/app/id").asLong();
        String clientId = created.at("/app/clientId").asText();
        OAuthGrant grant = grant(id, "membre-1");

        as(
                        json(
                                patch(APPS + "/" + id),
                                body(
                                        List.of("https://crm.example.com/v2/retour"),
                                        List.of("dossiers.read"))),
                        ORG,
                        "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activeGrants").value(1))
                .andExpect(
                        jsonPath("$.redirectUris[0]").value("https://crm.example.com/v2/retour"));
        assertThat(directory.get(clientId).scopes()).containsExactly(OAuthScope.DOSSIERS_READ);
        assertThat(grants.findById(grant.getId()).orElseThrow().scopeSet())
                .containsExactly(OAuthScope.DOSSIERS_READ);

        String rotated =
                as(post(APPS + "/" + id + "/secret"), ORG, "ADMIN")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.app.secretRotatedAt").exists())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(objectMapper.readTree(rotated).get("clientSecret").asText())
                .isNotEqualTo(created.get("clientSecret").asText());
    }

    @Test
    void deletingAnApp_revokesItsGrants_andHidesIt() throws Exception {
        long id = create(ORG).at("/app/id").asLong();
        OAuthGrant member = grant(id, "membre-1");
        OAuthGrant agency = grant(id, null);

        as(delete(APPS + "/" + id), ORG, "ADMIN").andExpect(status().isNoContent());

        assertThat(apps.findById(id).orElseThrow().getStatus()).isEqualTo(OAuthAppStatus.DELETED);
        for (OAuthGrant g : List.of(member, agency)) {
            OAuthGrant reread = grants.findById(g.getId()).orElseThrow();
            assertThat(reread.isActive()).isFalse();
            assertThat(reread.getRevokeReason()).isEqualTo(OAuthAppService.REVOKED_APP_DELETED);
        }
        as(get(APPS), ORG, "ADMIN").andExpect(jsonPath("$.length()").value(0));
        as(delete(APPS + "/" + id), ORG, "ADMIN").andExpect(status().isNotFound());
    }

    @Test
    void anAgencyHasAtMostTwentyApps_andTheModuleAndSubscriptionApply() throws Exception {
        for (int i = 0; i < OAuthAppService.MAX_APPS; i++) {
            create(ORG);
        }
        MockHttpServletRequestBuilder another = json(post(APPS), read("https://a.example.com/cb"));
        as(another, ORG, "ADMIN")
                .andExpect(status().isConflict())
                .andExpect(detail(startsWith("OAUTH_APP_LIMIT")));

        agencies.moduleOff(OTHER, Feature.ADDON_PUBLIC_API);
        as(get(APPS), OTHER, "ADMIN").andExpect(status().isForbidden());
        agencies.moduleOn(OTHER, Feature.ADDON_PUBLIC_API);
        agencies.readOnly(OTHER);
        as(json(post(APPS), read("https://a.example.com/cb")), OTHER, "ADMIN")
                .andExpect(status().isPaymentRequired());
    }

    private OAuthGrant grant(long appId, String subject) {
        OAuthGrant grant = new OAuthGrant();
        grant.setOrgId(ORG);
        grant.setAppId(appId);
        grant.setSubject(subject);
        grant.setScopeSet(Set.of(OAuthScope.DOSSIERS_READ, OAuthScope.DOSSIERS_WRITE));
        grant.setGrantedAt(LocalDateTime.now());
        return grants.saveAndFlush(grant);
    }
}
