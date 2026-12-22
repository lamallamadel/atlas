package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookSubscriptionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-28, lot 4.3 : chaque membre voit et retire ses autorisations, l'administrateur celles de
 * l'agence ; un retrait supprime les abonnements de l'autorisation et retire l'accord chez
 * Keycloak ; une autorisation inutilisée 90 jours expire (EX-OAU-010, 017 à 019, R-OAU-05).
 */
@BackendE2ETest
class OAuthGrantBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-OAUTH-GRANTS";
    private static final String OTHER = "ORG-OAUTH-GRANTS-B";

    @Autowired private OAuthAppService appService;
    @Autowired private OAuthGrantService grantService;
    @Autowired private OAuthGrantRepository grants;
    @Autowired private WebhookSubscriptionRepository subscriptions;
    @Autowired private MockOAuthClientDirectory directory;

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
                                        List.of("dossiers.read", "webhooks.manage")))
                        .app();
    }

    @AfterEach
    void clock() {
        grantService.setClock(Clock.systemDefaultZone());
    }

    private ResultActions as(MockHttpServletRequestBuilder req, String sub, String role)
            throws Exception {
        return mockMvc.perform(req.header("X-Org-Id", ORG).with(asUser(ORG, sub, role)));
    }

    private OAuthGrant grant(String subject, LocalDateTime lastUsed) {
        OAuthGrant grant = new OAuthGrant();
        grant.setOrgId(ORG);
        grant.setAppId(app.getId());
        grant.setSubject(subject);
        grant.setScopeSet(Set.of(OAuthScope.DOSSIERS_READ, OAuthScope.WEBHOOKS_MANAGE));
        grant.setGrantedAt(LocalDateTime.now().minusDays(1));
        grant.setLastUsedAt(lastUsed);
        return grants.saveAndFlush(grant);
    }

    private WebhookSubscriptionEntity hookOf(OAuthGrant grant) {
        WebhookSubscriptionEntity sub = new WebhookSubscriptionEntity();
        sub.setOrgId(ORG);
        sub.setName("Mon CRM");
        sub.setUrl("https://crm.example.com/hook");
        sub.setEventType("dossier.created");
        sub.setSecret("secret-de-test");
        sub.setCreatedVia("API");
        sub.setOauthGrantId(grant.getId());
        return subscriptions.saveAndFlush(sub);
    }

    @Test
    void aMemberSeesAndRevokesOnlyHisOwnGrants() throws Exception {
        OAuthGrant mine = grant("agent-1", null);
        OAuthGrant theirs = grant("agent-2", null);
        WebhookSubscriptionEntity hook = hookOf(mine);

        as(get("/api/v1/oauth-grants/mine"), "agent-1", "AGENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].appName").value("Mon CRM"))
                .andExpect(
                        jsonPath("$[0].scopes[*].value")
                                .value(org.hamcrest.Matchers.hasItem("dossiers.read")));
        as(delete("/api/v1/oauth-grants/mine/" + theirs.getId()), "agent-1", "AGENT")
                .andExpect(status().isNotFound());
        as(delete("/api/v1/oauth-grants/mine/" + mine.getId()), "agent-1", "AGENT")
                .andExpect(status().isNoContent());

        assertThat(grants.findById(mine.getId()).orElseThrow().getRevokeReason())
                .isEqualTo(OAuthGrantService.BY_MEMBER);
        assertThat(subscriptions.findById(hook.getId())).isEmpty();
        assertThat(grants.findById(theirs.getId()).orElseThrow().isActive()).isTrue();
        // Les rôles hors agence n'y ont pas accès.
        as(get("/api/v1/oauth-grants/mine"), "compta", "ACCOUNTANT")
                .andExpect(status().isForbidden());
    }

    @Test
    void theAdminSeesAllGrants_revokesThem_andReopensAgencyAccess() throws Exception {
        OAuthGrant member = grant("agent-1", null);
        OAuthGrant agency = grant(null, null);

        as(get("/api/v1/developer/oauth-grants"), "admin-1", "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        as(get("/api/v1/developer/oauth-grants"), "chef", "MANAGER")
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/api/v1/developer/oauth-grants")
                                .header("X-Org-Id", OTHER)
                                .with(asUser(OTHER, "admin-b", "ADMIN")))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(
                        delete("/api/v1/developer/oauth-grants/" + member.getId())
                                .header("X-Org-Id", OTHER)
                                .with(asUser(OTHER, "admin-b", "ADMIN")))
                .andExpect(status().isNotFound());

        as(delete("/api/v1/developer/oauth-grants/" + member.getId()), "admin-1", "ADMIN")
                .andExpect(status().isNoContent());
        as(delete("/api/v1/developer/oauth-grants/" + agency.getId()), "admin-1", "ADMIN")
                .andExpect(status().isNoContent());
        assertThat(grants.findById(member.getId()).orElseThrow().getRevokeReason())
                .isEqualTo(OAuthGrantService.BY_ADMIN);
        assertThat(grants.findById(agency.getId()).orElseThrow().isActive()).isFalse();

        String reopen = "/api/v1/developer/oauth-apps/" + app.getId() + "/agency-access";
        as(post(reopen), "admin-1", "ADMIN")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subject").doesNotExist());
        assertThat(grants.findFirstByAppIdAndSubjectIsNullOrderByIdDesc(app.getId()))
                .get()
                .matches(OAuthGrant::isActive)
                .matches(g -> !g.getId().equals(agency.getId()));
    }

    @Test
    void aDisabledMemberLosesHisGrants_andUnusedGrantsExpireAfterNinetyDays() {
        OAuthGrant first = grant("agent-1", LocalDateTime.now());
        OAuthGrant second = grant("agent-1", LocalDateTime.now());
        OAuthGrant other = grant("agent-2", LocalDateTime.now().minusDays(89));
        OAuthGrant stale = grant("agent-3", LocalDateTime.now().minusDays(91));
        OAuthGrant neverUsed = grant("agent-4", null);

        assertThat(grantService.revokeMember(ORG, "agent-1")).isEqualTo(2);
        assertThat(grants.findById(first.getId()).orElseThrow().getRevokeReason())
                .isEqualTo(OAuthGrantService.MEMBER_DISABLED);
        assertThat(grants.findById(second.getId()).orElseThrow().isActive()).isFalse();

        assertThat(grantService.expireUnused()).isEqualTo(1);
        assertThat(grants.findById(stale.getId()).orElseThrow().getRevokeReason())
                .isEqualTo(OAuthGrantService.EXPIRED);
        assertThat(grants.findById(other.getId()).orElseThrow().isActive()).isTrue();

        // Jamais utilisée : comptée depuis son octroi.
        Duration later = Duration.ofDays(OAuthGrantService.UNUSED_DAYS);
        grantService.setClock(Clock.offset(Clock.systemDefaultZone(), later));
        assertThat(grantService.expireUnused()).isEqualTo(2);
        assertThat(grants.findById(neverUsed.getId()).orElseThrow().isActive()).isFalse();
    }
}
