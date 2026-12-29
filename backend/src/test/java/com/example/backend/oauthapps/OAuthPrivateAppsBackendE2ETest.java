package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ApiUsageEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.ApiUsageRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-28, applications privées (D-OAU-07) : ce que les membres peuvent autoriser (EX-OAU-009,
 * D-OAU-04), l'ancien secret valable 24 h (EX-OAU-003), l'accès pour l'agence aux portées choisies
 * (EX-OAU-011), l'écran d'accord (EX-OAU-006) et le comptage par membre (EX-OAU-020).
 */
@BackendE2ETest
@RecordApplicationEvents
class OAuthPrivateAppsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-OAUTH-PRIV";
    private static final String OTHER = "ORG-OAUTH-PRIV-B";
    private static final String APPS = "/api/v1/developer/oauth-apps";
    private static final String POLICY = "/api/v1/developer/oauth-policy";
    private static final String API = "/api/public/v1";

    @Autowired private OAuthAppService appService;
    @Autowired private OAuthGrantRepository grants;
    @Autowired private MockOAuthClientDirectory directory;
    @Autowired private OAuthAppRequests requests;
    @Autowired private ApiUsageRepository usage;
    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private JwtAuthenticationConverter converter;
    @Autowired private ApplicationEvents events;

    private OAuthApp app;

    @BeforeEach
    void app() {
        requests.reset();
        app = create(ORG, false, null);
    }

    private OAuthApp create(String org, boolean membersAllowed, List<String> agencyScopes) {
        return appService
                .create(
                        org,
                        new OAuthAppService.AppRequest(
                                "Mon CRM",
                                null,
                                List.of("https://crm.example.com/retour"),
                                List.of("dossiers.read", "dossiers.write", "offline_access"),
                                membersAllowed,
                                agencyScopes))
                .app();
    }

    private ResultActions as(MockHttpServletRequestBuilder req, String org, String role)
            throws Exception {
        return mockMvc.perform(req.header("X-Org-Id", org).with(asUser(org, "u-" + role, role)));
    }

    private static MockHttpServletRequestBuilder json(
            MockHttpServletRequestBuilder req, String body) {
        return req.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** Jeton Keycloak de l'application : pour un membre ({@code sub}) ou pour l'agence. */
    private Jwt token(String sub, String scope, String... roles) {
        boolean agency = sub == null;
        Instant now = Instant.now();
        var builder =
                Jwt.withTokenValue("app-token")
                        .header("alg", "none")
                        .claim("azp", app.getClientId())
                        .claim("app_org_id", app.getOrgId())
                        .claim("scope", scope)
                        .claim("sub", agency ? "sa-" + app.getClientId() : sub)
                        .claim(
                                "preferred_username",
                                agency ? "service-account-" + app.getClientId() : sub)
                        .claim("realm_access", Map.of("roles", List.of(roles)))
                        .issuedAt(now)
                        .expiresAt(now.plusSeconds(900));
        if (!agency) {
            builder.claim("org_id", ORG).claim("name", "Nadia Agent");
        }
        return builder.build();
    }

    private ResultActions call(MockHttpServletRequestBuilder req, Jwt token) throws Exception {
        return mockMvc.perform(
                req.with(
                        SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(token)
                                .authorities(j -> converter.convert(j).getAuthorities())));
    }

    private Dossier dossier() {
        return testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("Lu").persist();
    }

    private long alerts() {
        return events.stream(AgencyAlert.class)
                .filter(a -> a.agencyOrgIds().contains(ORG))
                .filter(a -> a.subject().contains("Mon CRM"))
                .count();
    }

    private boolean memberGrant(String sub) {
        return grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), sub)
                .filter(OAuthGrant::isActive)
                .isPresent();
    }

    /** CA-OAU-003 : sans permission, l'accord est refusé et l'administrateur reçoit la demande. */
    @Test
    void aMemberCannotUseAnAppTheAdminHasNotAllowed_andTheAdminsGetTheRequest() throws Exception {
        Dossier d = dossier();
        Jwt agent = token("agent-1", "openid dossiers.read", "AGENT");

        String body =
                call(get(API + "/dossiers/" + d.getId()), agent)
                        .andExpect(status().isForbidden())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("OAUTH_APP_NOT_ALLOWED").contains("transmise");
        assertThat(memberGrant("agent-1")).isFalse();
        assertThat(directory.wasRevoked(app.getClientId(), "agent-1")).isTrue();
        assertThat(alerts()).isEqualTo(1);

        // Une seule demande par jour, même si le membre réessaie.
        call(get(API + "/dossiers/" + d.getId()), agent).andExpect(status().isForbidden());
        assertThat(alerts()).isEqualTo(1);

        // L'administrateur, lui, autorise toujours une application en son nom.
        call(get(API + "/dossiers/" + d.getId()), token("admin-1", "openid dossiers.read", "ADMIN"))
                .andExpect(status().isOk());
    }

    @Test
    void allowingAnAppOpensItToMembers_andTakingItBackPausesTheirGrantsWithoutErasingThem()
            throws Exception {
        Dossier d = dossier();
        Jwt agent = token("agent-1", "openid dossiers.read", "AGENT");

        as(json(put(POLICY + "/apps/" + app.getId()), "{\"allowed\":true}"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membersAllowed").value(true));
        assertThat(directory.get(app.getClientId()).membersAllowed()).isTrue();
        call(get(API + "/dossiers/" + d.getId()), agent).andExpect(status().isOk());
        assertThat(memberGrant("agent-1")).isTrue();

        as(json(put(POLICY + "/apps/" + app.getId()), "{\"allowed\":false}"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.membersAllowed").value(false));
        assertThat(directory.get(app.getClientId()).membersAllowed()).isFalse();
        String body =
                call(get(API + "/dossiers/" + d.getId()), agent)
                        .andExpect(status().isForbidden())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("ne permet plus");
        assertThat(memberGrant("agent-1")).isTrue();
        assertThat(alerts()).isZero();

        mockMvc.perform(
                        get("/api/v1/oauth-grants/mine")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "agent-1", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].paused").value(true));

        as(json(put(POLICY + "/apps/" + app.getId()), "{\"allowed\":true}"), ORG, "ADMIN")
                .andExpect(status().isOk());
        call(get(API + "/dossiers/" + d.getId()), agent).andExpect(status().isOk());
    }

    /** D-OAU-04 : « seulement les applications permises » par défaut ; « aucune » ferme tout. */
    @Test
    void thePolicyIsAllowedOnlyByDefault_theManagerReadsIt_andNoneClosesEveryApp()
            throws Exception {
        as(get(POLICY), ORG, "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberPolicy").value("ALLOWED_ONLY"));
        as(json(put(POLICY), "{\"memberPolicy\":\"NONE\"}"), ORG, "MANAGER")
                .andExpect(status().isForbidden());
        as(get(POLICY), ORG, "AGENT").andExpect(status().isForbidden());
        as(json(put(POLICY), "{\"memberPolicy\":\"ANY_VERIFIED\"}"), ORG, "ADMIN")
                .andExpect(status().isBadRequest());

        appService.setAllowedForMembers(ORG, app.getId(), true);
        as(json(put(POLICY), "{\"memberPolicy\":\"NONE\"}"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberPolicy").value("NONE"));
        assertThat(directory.get(app.getClientId()).membersAllowed()).isFalse();
        as(get(POLICY), OTHER, "ADMIN").andExpect(jsonPath("$.memberPolicy").value("ALLOWED_ONLY"));

        Dossier d = dossier();
        call(get(API + "/dossiers/" + d.getId()), token("agent-2", "openid dossiers.read", "AGENT"))
                .andExpect(status().isForbidden());
        assertThat(alerts()).isZero();
    }

    @Test
    void anAppOfAnotherAgencyCannotBeAllowed_andTheModuleMustBeOn() throws Exception {
        as(json(put(POLICY + "/apps/" + app.getId()), "{\"allowed\":true}"), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(json(put(POLICY + "/apps/" + app.getId()), "{\"allowed\":true}"), ORG, "MANAGER")
                .andExpect(status().isForbidden());
        as(json(put(POLICY + "/apps/" + app.getId()), "{}"), ORG, "ADMIN")
                .andExpect(status().isBadRequest());
        agencies.moduleOff(ORG, Feature.ADDON_PUBLIC_API);
        try {
            as(get(POLICY), ORG, "ADMIN").andExpect(status().isForbidden());
        } finally {
            agencies.moduleOn(ORG, Feature.ADDON_PUBLIC_API);
        }
    }

    /** EX-OAU-003 : l'ancien secret vaut encore 24 h, sauf si l'administrateur le coupe. */
    @Test
    void aNewSecretKeepsTheOldOneFor24Hours_unlessTheAdminCutsIt() throws Exception {
        String answer =
                as(post(APPS + "/" + app.getId() + "/secret"), ORG, "ADMIN")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        JsonNode rotated = objectMapper.readTree(answer);
        assertThat(rotated.get("clientSecret").asText()).isNotBlank();
        assertThat(rotated.at("/app/previousSecretUntil").isNull()).isFalse();
        assertThat(directory.previousSecret(app.getClientId())).isEqualTo(Duration.ofHours(24));

        as(delete(APPS + "/" + app.getId() + "/secret/previous"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.previousSecretUntil").doesNotExist());
        assertThat(directory.previousSecret(app.getClientId())).isEqualTo(Duration.ZERO);

        as(post(APPS + "/" + app.getId() + "/secret?keepPrevious=false"), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.previousSecretUntil").doesNotExist());
        assertThat(directory.previousSecret(app.getClientId())).isEqualTo(Duration.ZERO);

        as(post(APPS + "/" + app.getId() + "/secret"), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(delete(APPS + "/" + app.getId() + "/secret/previous"), ORG, "MANAGER")
                .andExpect(status().isForbidden());
    }

    /** EX-OAU-011 : l'administrateur choisit les portées de l'accès pour l'agence. */
    @Test
    void theAgencyAccessHasTheScopesTheAdminChose() throws Exception {
        OAuthApp narrow = create(ORG, false, List.of("dossiers.read"));
        OAuthGrant agency =
                grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(narrow.getId()).orElseThrow();
        assertThat(agency.scopeSet()).containsExactly(OAuthScope.DOSSIERS_READ);
        assertThat(directory.agencyAccess(narrow.getClientId())).isNull();

        app = narrow;
        String body =
                call(
                                post(API + "/leads")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Nadia\",\"phone\":\"+212612345678\"}"),
                                token(null, "dossiers.read dossiers.write"))
                        .andExpect(status().isForbidden())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).contains("OAUTH_SCOPE_REQUIRED");

        as(
                        json(
                                post(APPS + "/" + narrow.getId() + "/agency-access"),
                                "{\"scopes\":[\"dossiers.read\",\"dossiers.write\"]}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scopes.length()").value(2));
        assertThat(grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(narrow.getId()))
                .get()
                .extracting(OAuthGrant::getId)
                .isEqualTo(agency.getId());

        // Jamais plus que l'application, jamais vide, jamais une portée inconnue.
        as(
                        json(
                                post(APPS + "/" + narrow.getId() + "/agency-access"),
                                "{\"scopes\":[\"annonces.read\"]}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest());
        as(
                        json(
                                post(APPS + "/" + narrow.getId() + "/agency-access"),
                                "{\"scopes\":[]}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest());

        OAuthApp none = create(ORG, false, List.of());
        assertThat(grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(none.getId())).isEmpty();
        assertThat(directory.agencyAccess(none.getClientId())).isFalse();

        String refused =
                as(
                                json(
                                        post(APPS),
                                        "{\"name\":\"X\",\"redirectUris\":[\"https://x.example.com/r\"],"
                                                + "\"scopes\":[\"dossiers.read\"],"
                                                + "\"agencyScopes\":[\"dossiers.write\"]}"),
                                ORG,
                                "ADMIN")
                        .andExpect(status().isBadRequest())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(refused).contains("OAUTH_SCOPE_NOT_IN_APP");
    }

    /**
     * EX-OAU-020 : chaque appel est compté pour l'application et le membre ; limite de l'agence.
     */
    @Test
    void callsAreCountedPerMember_andTheLimitIsTheAgencyCeiling() throws Exception {
        appService.setAllowedForMembers(ORG, app.getId(), true);
        Dossier d = dossier();
        call(get(API + "/dossiers/" + d.getId()), token("agent-1", "openid dossiers.read", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Limit", "60"));
        call(get(API + "/dossiers/" + d.getId()), token(null, "dossiers.read"))
                .andExpect(status().isOk());

        List<ApiUsageEntity> rows =
                usage.findAll().stream()
                        .filter(u -> app.getId().equals(u.getOauthAppId()))
                        .toList();
        assertThat(rows)
                .extracting(ApiUsageEntity::getSubject)
                .containsExactlyInAnyOrder("agent-1", null);
        assertThat(rows).allMatch(u -> u.getApiKeyId() == null && u.getRequestCount() == 1);

        mockMvc.perform(
                        get("/api/v1/oauth-grants/mine")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "agent-1", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].requestsLast30Days").value(1))
                .andExpect(jsonPath("$[0].paused").value(false));
    }
}
