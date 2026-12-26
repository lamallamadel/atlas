package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.server.ResponseStatusException;

/** SF-29, lot 1 : une connexion d'assistant est un client public de l'agence, sans secret. */
@BackendE2ETest
class McpConnectionBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-MCP-CONNEXION";

    @Autowired private OAuthAppService service;
    @Autowired private OAuthGrantService grants;
    @Autowired private OAuthAppRepository apps;
    @Autowired private MockOAuthClientDirectory directory;

    private static void refused(Runnable action, int status, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> {
                            assertThat(e.getStatusCode().value()).isEqualTo(status);
                            assertThat(e.getReason()).contains(code);
                        });
    }

    @Test
    void aClaudeConnectionHasNoSecretAndTheExactCallback() {
        OAuthApp app = service.createMcp(ORG, McpAssistant.CLAUDE, null);

        assertThat(app.getKind()).isEqualTo(OAuthAppKind.MCP);
        assertThat(app.getClientId()).matches("atlas-mcp-[0-9a-f]{16}");
        assertThat(app.getName()).isEqualTo("Claude");
        assertThat(app.redirectUriList())
                .containsExactly("https://claude.ai/api/mcp/auth_callback");
        assertThat(app.scopeSet())
                .containsExactlyInAnyOrder(
                        OAuthScope.DOSSIERS_READ,
                        OAuthScope.DOSSIERS_WRITE,
                        OAuthScope.DOSSIERS_ASSIGN,
                        OAuthScope.ANNONCES_READ,
                        OAuthScope.APPOINTMENTS_READ,
                        OAuthScope.APPOINTMENTS_WRITE,
                        OAuthScope.TASKS_WRITE,
                        OAuthScope.REPORTS_READ,
                        OAuthScope.OFFLINE_ACCESS);
        assertThat(directory.get(app.getClientId()).kind()).isEqualTo(OAuthAppKind.MCP);
        assertThat(directory.hasSecret(app.getClientId())).isFalse();
    }

    /** Une connexion faite avant une nouvelle portée la reçoit, sans être recréée. */
    @Test
    void anOlderConnectionReceivesTheNewScopes() {
        OAuthApp app = service.createMcp(ORG, McpAssistant.CLAUDE, null);
        app.setScopeSet(java.util.Set.of(OAuthScope.DOSSIERS_READ));

        assertThat(service.completeMcpScopes()).isEqualTo(1);

        assertThat(app.scopeSet()).contains(OAuthScope.DOSSIERS_ASSIGN, OAuthScope.TASKS_WRITE);
        assertThat(directory.get(app.getClientId()).scopes()).contains(OAuthScope.DOSSIERS_ASSIGN);
        assertThat(service.completeMcpScopes()).isZero();
    }

    @Test
    void claudeCodeReturnsToTheMachineOnAnyPort() {
        // Keycloak n'ignore le port que si l'adresse enregistrée n'en a pas (essai, doc 21).
        assertThat(service.createMcp(ORG, McpAssistant.CLAUDE_CODE, null).redirectUriList())
                .containsExactly("http://localhost/callback", "http://127.0.0.1/callback");
    }

    @Test
    void chatGptAcceptsOnlyItsOwnCallbacks() {
        for (String uri :
                List.of(
                        "https://evil.example/connector/oauth/x",
                        "http://chatgpt.com/connector/oauth/x",
                        "https://chatgpt.com.evil.example/connector/oauth/x",
                        "https://chatgpt.com/autre")) {
            refused(
                    () -> service.createMcp(ORG, McpAssistant.CHATGPT, uri),
                    400,
                    "MCP_REDIRECT_URI");
        }
        OAuthApp app =
                service.createMcp(
                        ORG, McpAssistant.CHATGPT, " https://chatgpt.com/connector/oauth/abc_1 ");
        assertThat(app.redirectUriList())
                .containsExactly("https://chatgpt.com/connector/oauth/abc_1");
        service.deleteMcp(ORG, app.getId());
        assertThat(service.createMcp(ORG, McpAssistant.CHATGPT, "").redirectUriList())
                .containsExactly("https://chatgpt.com/connector_platform_oauth_redirect");
    }

    @Test
    void oneConnectionPerAssistant_andDeletingReopensTheChoice() {
        OAuthApp first = service.createMcp(ORG, McpAssistant.CLAUDE, null);
        refused(
                () -> service.createMcp(ORG, McpAssistant.CLAUDE, null),
                409,
                "MCP_CONNECTION_EXISTS");
        assertThat(service.createMcp("ORG-MCP-AUTRE", McpAssistant.CLAUDE, null).getId())
                .isNotNull();

        refused(() -> service.deleteMcp("ORG-MCP-AUTRE", first.getId()), 404, "introuvable");
        service.deleteMcp(ORG, first.getId());
        assertThat(service.createMcp(ORG, McpAssistant.CLAUDE, null).getClientId())
                .isNotEqualTo(first.getClientId());
        assertThat(service.listMcp(ORG)).hasSize(1);
    }

    @Test
    void theDeveloperScreenNeverTouchesAnAssistantConnection() {
        OAuthApp mcp = service.createMcp(ORG, McpAssistant.CLAUDE, null);

        assertThat(service.list(ORG)).isEmpty();
        refused(() -> service.rotateSecret(ORG, mcp.getId()), 404, "introuvable");
        refused(() -> service.delete(ORG, mcp.getId()), 404, "introuvable");
        // Pas de mode « toute l'agence » pour un assistant (R-MCP-03).
        refused(() -> grants.allowAgency(ORG, mcp.getId()), 404, "introuvable");
    }

    @Test
    void privateAppsKeepTheirKindAndTheirScopes() {
        OAuthApp app =
                service.create(
                                ORG,
                                new OAuthAppService.AppRequest(
                                        "Mon CRM",
                                        null,
                                        List.of("https://crm.example.com/retour"),
                                        List.of("dossiers.read")))
                        .app();
        assertThat(apps.findById(app.getId()).orElseThrow().getKind())
                .isEqualTo(OAuthAppKind.SERVER);
        assertThat(directory.hasSecret(app.getClientId())).isTrue();
        refused(() -> service.deleteMcp(ORG, app.getId()), 404, "introuvable");
        refused(
                () ->
                        service.create(
                                ORG,
                                new OAuthAppService.AppRequest(
                                        "Autre",
                                        null,
                                        List.of("https://crm.example.com/retour"),
                                        List.of("tasks.write"))),
                400,
                "OAUTH_SCOPE_UNKNOWN");
    }
}
