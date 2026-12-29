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

    /** EX-OAU-006, EX-OAU-009 : ce que login-oauth-grant.ftl du thème Atlas lit sur le client. */
    @Test
    void aPrivateAppTellsTheConsentScreenItsAgencyAndWhetherMembersMayUseIt() {
        ClientRepresentation privateApp =
                KeycloakOAuthClientDirectory.newClient(
                        new OAuthClientDirectory.ClientSpec(
                                "atlas-app-x",
                                "ORG-1",
                                "X",
                                null,
                                List.of("https://x.example.com/retour"),
                                Set.of(OAuthScope.DOSSIERS_READ),
                                OAuthAppKind.SERVER,
                                "Agence du Port",
                                false),
                        MCP);
        assertThat(privateApp.getAttributes())
                .containsEntry(KeycloakOAuthClientDirectory.AGENCY_ATTRIBUTE, "Agence du Port")
                .containsEntry(KeycloakOAuthClientDirectory.MEMBERS_ATTRIBUTE, "false");

        assertThat(client(OAuthAppKind.MCP).getAttributes())
                .doesNotContainKeys(
                        KeycloakOAuthClientDirectory.AGENCY_ATTRIBUTE,
                        KeycloakOAuthClientDirectory.MEMBERS_ATTRIBUTE);
    }

    /** EX-OAU-003 : Keycloak accepte l'ancien secret jusqu'à la date de fin, en secondes. */
    @Test
    void theOldSecretStaysValidUntilItsEnd_orIsClearedAtOnce() {
        Map<String, String> kept =
                KeycloakOAuthClientDirectory.rotatedAttributes(
                        "ancien", 1_000L, java.time.Duration.ofHours(24));
        assertThat(kept)
                .containsEntry(KeycloakOAuthClientDirectory.ROTATED_SECRET, "ancien")
                .containsEntry(KeycloakOAuthClientDirectory.ROTATED_CREATED, "1000")
                .containsEntry(KeycloakOAuthClientDirectory.ROTATED_EXPIRES, "87400");

        for (Map<String, String> cleared :
                List.of(
                        KeycloakOAuthClientDirectory.rotatedAttributes(
                                "ancien", 1_000L, java.time.Duration.ZERO),
                        KeycloakOAuthClientDirectory.rotatedAttributes(null, 0, null))) {
            assertThat(cleared.values()).containsOnly("");
            assertThat(cleared).containsKey(KeycloakOAuthClientDirectory.ROTATED_SECRET);
        }
    }
}
