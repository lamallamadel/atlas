package com.example.backend.oauthapps;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;

/** Ce qu'Atlas demande à Keycloak : les jetons factices des autres tests ne le vérifient pas. */
class KeycloakOAuthClientDirectoryTest {

    private static final String MCP = "https://atlas.example/api/public/mcp";

    private static ClientRepresentation client(OAuthAppKind kind) {
        return KeycloakOAuthClientDirectory.newClient(
                new OAuthClientDirectory.ClientSpec(
                        "atlas-x",
                        "ORG-1",
                        "X",
                        null,
                        List.of("https://claude.ai/api/mcp/auth_callback"),
                        Set.of(OAuthScope.DOSSIERS_READ),
                        kind),
                MCP);
    }

    private static Map<String, Map<String, String>> mappers(ClientRepresentation client) {
        return client.getProtocolMappers().stream()
                .collect(
                        Collectors.toMap(
                                ProtocolMapperRepresentation::getName,
                                ProtocolMapperRepresentation::getConfig));
    }

    @Test
    void anAssistantIsAPublicClientWhoseTokensOnlyNameTheMcpServer() {
        ClientRepresentation c = client(OAuthAppKind.MCP);

        assertThat(c.isPublicClient()).isTrue();
        assertThat(c.isServiceAccountsEnabled()).isFalse();
        assertThat(c.isConsentRequired()).isTrue();
        assertThat(c.isFullScopeAllowed()).isFalse();
        assertThat(c.getAttributes()).containsEntry("pkce.code.challenge.method", "S256");
        assertThat(mappers(c).get("mcp_audience")).containsEntry("included.custom.audience", MCP);
    }

    @Test
    void aPrivateAppStaysConfidentialAndHasNoMcpAudience() {
        ClientRepresentation c = client(OAuthAppKind.SERVER);

        assertThat(c.isPublicClient()).isFalse();
        assertThat(c.isServiceAccountsEnabled()).isTrue();
        assertThat(mappers(c)).doesNotContainKey("mcp_audience");
    }

    /** Sans l'agence du membre dans le jeton, tout appel fait en son nom est refusé (403). */
    @Test
    void everyMemberTokenCarriesTheAgencyOfTheMemberAndOfTheApp() {
        for (OAuthAppKind kind : OAuthAppKind.values()) {
            Map<String, Map<String, String>> found = mappers(client(kind));
            assertThat(found.get("org_id"))
                    .containsEntry("user.attribute", "orgId")
                    .containsEntry("claim.name", "org_id")
                    .containsEntry("access.token.claim", "true");
            assertThat(found.get("app_org_id")).containsEntry("claim.value", "ORG-1");
        }
    }

    /**
     * Dès qu'un client nomme des portées facultatives, Keycloak n'ajoute plus celles du realm :
     * sans « roles » et « profile », le jeton n'a ni rôle ni nom et tout appel est refusé (403).
     */
    @Test
    void everyTokenCarriesTheRolesAndTheNameOfTheMember_butNotTheEmail() {
        for (OAuthAppKind kind : OAuthAppKind.values()) {
            assertThat(client(kind).getDefaultClientScopes())
                    .containsExactlyInAnyOrder("roles", "profile");
        }
    }
}
