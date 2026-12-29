package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ApiUsageEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.ApiUsageRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-28, lot 4.2 : l'API publique accepte les jetons Keycloak des applications d'agence, avec les
 * droits du membre (rôle, « mes dossiers ») limités aux portées accordées, ou ceux de l'agence en
 * mode serveur à serveur (EX-OAU-006, 007, 012, 013, 020).
 */
@BackendE2ETest
class PublicApiOAuthBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-OAUTH-API";
    private static final String OTHER = "ORG-OAUTH-API-B";
    private static final String API = "/api/public/v1";
    private static final String HOOK =
            "{\"event\":\"dossier.created\",\"url\":\"https://crm.example.com/hook\"}";

    @Autowired private com.example.backend.service.WebhookService webhooks;
    @Autowired private OAuthAppService appService;
    @Autowired private OAuthGrantRepository grants;
    @Autowired private DossierRepository dossiers;
    @Autowired private ApiUsageRepository usage;
    @Autowired private WebhookSubscriptionRepository subscriptions;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private JwtAuthenticationConverter converter;

    private OAuthApp app;

    @BeforeEach
    void app() {
        app =
                appService
                        .create(
                                ORG,
                                new OAuthAppService.AppRequest(
                                        "Mon CRM",
                                        null,
                                        List.of("https://crm.example.com/retour"),
                                        List.of(
                                                "dossiers.read",
                                                "dossiers.write",
                                                "annonces.read",
                                                "webhooks.manage"),
                                        // Les membres de ces tests l'autorisent (EX-OAU-009).
                                        true,
                                        null))
                        .app();
    }

    /** Jeton tel que Keycloak le délivre à l'application pour un membre, ou pour l'agence. */
    private Jwt token(
            String memberOrg, String sub, String scope, Instant issuedAt, String... roles) {
        boolean agency = sub == null;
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
                        .issuedAt(issuedAt)
                        .expiresAt(issuedAt.plusSeconds(900));
        if (!agency) {
            builder.claim("org_id", memberOrg).claim("name", "Nadia Agent");
        }
        return builder.build();
    }

    private Jwt member(String scope, String... roles) {
        String[] effective = roles.length == 0 ? new String[] {"AGENT"} : roles;
        return token(ORG, "membre-1", scope, Instant.now(), effective);
    }

    private ResultActions call(MockHttpServletRequestBuilder req, Jwt token) throws Exception {
        return mockMvc.perform(
                req.with(
                        SecurityMockMvcRequestPostProcessors.jwt()
                                .jwt(token)
                                .authorities(j -> converter.convert(j).getAuthorities())));
    }

    private static String refusal(ResultActions actions, int status) throws Exception {
        actions.andExpect(status().is(status));
        return actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private Dossier dossier(String org, String name) {
        return testDataBuilder.dossierBuilder().withOrgId(org).withLeadName(name).persist();
    }

    private OAuthGrant memberGrant() {
        return grants.findFirstByAppIdAndSubjectOrderByIdDesc(app.getId(), "membre-1")
                .orElseThrow();
    }

    /** CA-MCP-001 : hors de l'API publique, l'application aurait tous les droits du membre. */
    @Test
    void anApplicationTokenNeverOpensTheInternalRoutes() throws Exception {
        for (String path :
                List.of(
                        "/api/v1/dossiers",
                        "/api/v1/me",
                        "/api/v1/team",
                        "/api/v1/oauth-grants/mine")) {
            call(get(path).header(TENANT_HEADER, ORG), member("openid dossiers.read", "ADMIN"))
                    .andExpect(status().isForbidden());
        }
        call(
                        get("/api/v1/dossiers").header(TENANT_HEADER, ORG),
                        token(null, null, "dossiers.read", Instant.now(), "ADMIN"))
                .andExpect(status().isForbidden());
        call(
                        get("/api/v1/owner/mandate-requests").header(TENANT_HEADER, ORG),
                        member("openid dossiers.read", "OWNER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aMemberReadsWithTheScopesHeGranted_andEachRouteChecksItsOwn() throws Exception {
        Dossier d = dossier(ORG, "Lu");
        Jwt read = member("openid dossiers.read appointments.read");

        call(get(API + "/dossiers/" + d.getId()), read)
                .andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Limit", "60"));
        // appointments.read est dans le jeton mais pas dans l'application.
        assertThat(refusal(call(get(API + "/appointments"), read), 403))
                .contains("OAUTH_SCOPE_REQUIRED");
        assertThat(refusal(call(get(API + "/annonces"), read), 403)).contains("annonces.read");
        // Une route sans portée déclarée reste aux clés d'API.
        call(get(API + "/syndication/mubawab"), read).andExpect(status().isForbidden());

        OAuthGrant grant = memberGrant();
        assertThat(grant.getOrgId()).isEqualTo(ORG);
        assertThat(grant.scopeSet()).containsExactly(OAuthScope.DOSSIERS_READ);
        assertThat(grant.getLastUsedAt()).isNotNull();
        assertThat(usage.findAll())
                .filteredOn(u -> app.getId().equals(u.getOauthAppId()))
                .extracting(ApiUsageEntity::getEndpoint)
                .contains("GET /api/public/v1/dossiers/{id}");
    }

    @Test
    void writesAreSignedByTheMemberViaTheApp_orByTheAppForTheAgency() throws Exception {
        String body =
                call(
                                post(API + "/leads")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"name\":\"Lead du CRM\","
                                                        + "\"phone\":\"+212600000071\"}"),
                                member("dossiers.write"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        long created = objectMapper.readTree(body).get("dossierId").asLong();
        assertThat(dossiers.findById(created).orElseThrow().getCreatedBy())
                .isEqualTo("Nadia Agent via « Mon CRM »");

        Jwt agency = token(null, null, "dossiers.write", Instant.now());
        call(
                        post(API + "/dossiers/" + created + "/notes")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\"Synchronisé\"}"),
                        agency)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author").value("Application « Mon CRM »"));
        assertThat(grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(app.getId())).isPresent();
    }

    @Test
    void anAgentLimitedToHisDossiers_staysLimitedThroughTheApp() throws Exception {
        Dossier mine = dossier(ORG, "À moi");
        Dossier theirs = dossier(ORG, "À lui");
        mine.setAssignedTo("membre-1");
        theirs.setAssignedTo("membre-2");
        dossiers.saveAndFlush(mine);
        dossiers.saveAndFlush(theirs);
        Dossier foreign = dossier(OTHER, "Ailleurs");
        mockMvc.perform(
                        put("/api/v1/team/settings")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "admin-1", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());

        Jwt read = member("dossiers.read");
        call(get(API + "/dossiers/" + mine.getId()), read).andExpect(status().isOk());
        call(get(API + "/dossiers/" + theirs.getId()), read).andExpect(status().isNotFound());
        call(get(API + "/dossiers/" + foreign.getId()), read).andExpect(status().isNotFound());
        // Le manager voit toute l'agence.
        Jwt manager = token(ORG, "chef", "dossiers.read", Instant.now(), "MANAGER");
        call(get(API + "/dossiers/" + theirs.getId()), manager).andExpect(status().isOk());
    }

    @Test
    void aTokenIsRefused_forADeletedApp_anotherAgency_aRole_orARevokedGrant() throws Exception {
        // Membre d'une autre agence (application privée).
        Jwt intruder = token(OTHER, "intrus", "dossiers.read", Instant.now(), "ADMIN");
        assertThat(refusal(call(get(API + "/dossiers"), intruder), 403))
                .contains("OAUTH_APP_OTHER_AGENCY");
        // Le comptable seul n'a pas accès aux dossiers par une application.
        Jwt accountant = member("dossiers.read", "ACCOUNTANT");
        assertThat(refusal(call(get(API + "/dossiers"), accountant), 403))
                .contains("OAUTH_ROLE_REFUSED");

        // Accord retiré : le jeton d'avant est refusé, un jeton d'après le consentement passe.
        call(get(API + "/dossiers"), member("dossiers.read")).andExpect(status().isOk());
        OAuthGrant grant = memberGrant();
        grant.revoke(LocalDateTime.now(), "admin", "TEST");
        grants.saveAndFlush(grant);
        Instant earlier = Instant.now().minusSeconds(60);
        Jwt before = token(ORG, "membre-1", "dossiers.read", earlier, "AGENT");
        assertThat(refusal(call(get(API + "/dossiers"), before), 401))
                .contains("OAUTH_GRANT_REVOKED");
        Instant later = Instant.now().plusSeconds(5);
        Jwt after = token(ORG, "membre-1", "dossiers.read", later, "AGENT");
        call(get(API + "/dossiers"), after).andExpect(status().isOk());
        assertThat(memberGrant().isActive()).isTrue();
        assertThat(memberGrant().getId()).isNotEqualTo(grant.getId());

        // Application supprimée par l'agence.
        appService.delete(ORG, app.getId());
        assertThat(refusal(call(get(API + "/dossiers"), after), 401))
                .contains("OAUTH_APP_INACTIVE");
    }

    @Test
    void aWebhookMadeByAnAppRemembersItsGrant() throws Exception {
        String body =
                call(
                                post(API + "/webhooks")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(HOOK),
                                token(
                                        null,
                                        null,
                                        "webhooks.manage dossiers.read",
                                        Instant.now()))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        WebhookSubscriptionEntity created =
                subscriptions
                        .findById(objectMapper.readTree(body).get("id").asLong())
                        .orElseThrow();
        assertThat(created.getOauthGrantId())
                .isEqualTo(
                        grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(app.getId())
                                .orElseThrow()
                                .getId());
        assertThat(created.getDescription()).isEqualTo("Créé par l'application « Mon CRM »");
    }

    /** R-OAU-08 : une application ne reçoit que les événements de ce qu'elle peut lire. */
    @Test
    void anAppOnlyReceivesTheEventsItsScopesAllow() throws Exception {
        var ask =
                post(API + "/webhooks").contentType(MediaType.APPLICATION_JSON).content(HOOK);
        assertThat(refusal(call(ask, token(null, null, "webhooks.manage", Instant.now())), 403))
                .contains("OAUTH_SCOPE_REQUIRED");
        call(
                        post(API + "/webhooks")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(HOOK),
                        member("webhooks.manage dossiers.read"))
                .andExpect(status().isCreated());
        assertThat(webhooks.enqueue(ORG, "dossier.created", Map.of())).isEqualTo(1);

        // Accès réduits, puis autorisation retirée : plus rien ne part.
        OAuthGrant grant = memberGrant();
        grant.setScopeSet(java.util.Set.of(OAuthScope.WEBHOOKS_MANAGE));
        grants.saveAndFlush(grant);
        assertThat(webhooks.enqueue(ORG, "dossier.created", Map.of())).isZero();
    }

    @Test
    void anAtlasScreenTokenIsNotAnAppToken() throws Exception {
        Jwt screen =
                Jwt.withTokenValue("screen")
                        .header("alg", "none")
                        .claim("azp", "atlas-frontend")
                        .claim("sub", "membre-1")
                        .claim("org_id", ORG)
                        .claim("realm_access", Map.of("roles", List.of("ADMIN")))
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(300))
                        .build();
        call(get(API + "/dossiers"), screen).andExpect(status().isUnauthorized());
    }
}
