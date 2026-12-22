package com.example.backend.oauthapps;

import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.ClientResource;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Clients OAuth des applications d'agence dans Keycloak (SF-28, D-OAU-01). Les portées sont les
 * « client scopes » créés par {@code keycloak-realm-hardening.sh} ; l'agence de l'application part
 * dans le jeton sous {@code app_org_id}, distincte de l'agence du membre ({@code org_id}).
 */
@Component
@ConditionalOnProperty(
        name = "atlas.security.mock-auth-enabled",
        havingValue = "false",
        matchIfMissing = true)
class KeycloakOAuthClientDirectory implements OAuthClientDirectory {

    private static final Logger log = LoggerFactory.getLogger(KeycloakOAuthClientDirectory.class);

    /** Rôles d'agence que le jeton d'une application peut porter (ceux du membre, pas plus). */
    private static final List<String> AGENCY_ROLES =
            List.of("ADMIN", "MANAGER", "AGENT", "PRO", "ACCOUNTANT");

    private final ObjectProvider<Keycloak> keycloak;
    private final String realm;

    KeycloakOAuthClientDirectory(
            ObjectProvider<Keycloak> keycloak,
            @Value("${keycloak.admin.realm:${keycloak.realm:myrealm}}") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    @Override
    public String create(ClientSpec spec) {
        RealmResource resource = realm();
        ClientRepresentation client = representation(spec);
        client.setProtocol("openid-connect");
        client.setPublicClient(false);
        client.setClientAuthenticatorType("client-secret");
        client.setStandardFlowEnabled(true);
        client.setImplicitFlowEnabled(false);
        client.setDirectAccessGrantsEnabled(false);
        client.setServiceAccountsEnabled(true);
        client.setConsentRequired(true);
        client.setFullScopeAllowed(false);
        client.setWebOrigins(List.of());
        client.setProtocolMappers(List.of(orgMapper(spec.orgId())));
        try (Response response = resource.clients().create(client)) {
            if (response.getStatus() != 201) {
                log.warn("Client OAuth refusé par Keycloak : {}", response.getStatus());
                throw unavailable();
            }
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Keycloak injoignable : {}", e.getMessage());
            throw unavailable();
        }
        try {
            ClientResource created = client(resource, spec.clientId());
            List<RoleRepresentation> roles = new ArrayList<>();
            for (String role : AGENCY_ROLES) {
                try {
                    roles.add(resource.roles().get(role).toRepresentation());
                } catch (WebApplicationException missing) {
                    log.debug("Rôle {} absent du realm", role);
                }
            }
            created.getScopeMappings().realmLevel().add(roles);
            return created.getSecret().getValue();
        } catch (RuntimeException e) {
            log.error("Client OAuth {} inachevé, supprimé", spec.clientId(), e);
            delete(spec.clientId());
            throw unavailable();
        }
    }

    @Override
    public void update(ClientSpec spec) {
        try {
            RealmResource resource = realm();
            ClientResource existing = client(resource, spec.clientId());
            ClientRepresentation current = existing.toRepresentation();
            ClientRepresentation wanted = representation(spec);
            current.setName(wanted.getName());
            current.setDescription(wanted.getDescription());
            current.setRedirectUris(wanted.getRedirectUris());
            current.setAttributes(merge(current.getAttributes(), wanted.getAttributes()));
            existing.update(current);
            List<String> before =
                    Objects.requireNonNullElse(current.getOptionalClientScopes(), List.of());
            Map<String, String> ids =
                    resource.clientScopes().findAll().stream()
                            .collect(
                                    Collectors.toMap(
                                            s -> s.getName(), s -> s.getId(), (a, b) -> a));
            for (String name : before) {
                if (!wanted.getOptionalClientScopes().contains(name) && ids.containsKey(name)) {
                    existing.removeOptionalClientScope(ids.get(name));
                }
            }
            for (String name : wanted.getOptionalClientScopes()) {
                if (!before.contains(name) && ids.containsKey(name)) {
                    existing.addOptionalClientScope(ids.get(name));
                }
            }
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Client OAuth {} non mis à jour : {}", spec.clientId(), e.getMessage());
            throw unavailable();
        }
    }

    @Override
    public String rotateSecret(String clientId) {
        try {
            return client(realm(), clientId).generateNewSecret().getValue();
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Nouveau secret refusé pour {} : {}", clientId, e.getMessage());
            throw unavailable();
        }
    }

    @Override
    public void delete(String clientId) {
        try {
            RealmResource resource = realm();
            for (ClientRepresentation found : resource.clients().findByClientId(clientId)) {
                resource.clients().get(found.getId()).remove();
            }
        } catch (RuntimeException e) {
            log.error("Client OAuth {} non supprimé de Keycloak", clientId, e);
        }
    }

    @Override
    public void revokeMember(String clientId, String subject) {
        try {
            realm().users().get(subject).revokeConsent(clientId);
        } catch (RuntimeException e) {
            log.warn("Accord de {} non retiré chez Keycloak : {}", clientId, e.getMessage());
        }
    }

    @Override
    public void setAgencyAccess(String clientId, boolean enabled) {
        try {
            ClientResource client = client(realm(), clientId);
            ClientRepresentation current = client.toRepresentation();
            current.setServiceAccountsEnabled(enabled);
            client.update(current);
        } catch (RuntimeException e) {
            log.warn("Mode serveur à serveur de {} non changé : {}", clientId, e.getMessage());
        }
    }

    private static ClientRepresentation representation(ClientSpec spec) {
        ClientRepresentation client = new ClientRepresentation();
        client.setClientId(spec.clientId());
        client.setName(spec.name());
        client.setDescription(spec.description());
        client.setRedirectUris(spec.redirectUris());
        client.setAttributes(
                Map.of(
                        "pkce.code.challenge.method", "S256",
                        "post.logout.redirect.uris", "-",
                        // Jeton d'accès de 15 min (D-OAU-08) ; rotation des jetons de
                        // renouvellement réglée pour tout le realm (revokeRefreshToken).
                        "access.token.lifespan", "900"));
        client.setOptionalClientScopes(
                spec.scopes().stream().map(OAuthScope::value).toList());
        return client;
    }

    private static Map<String, String> merge(Map<String, String> current, Map<String, String> add) {
        Map<String, String> merged = new java.util.HashMap<>();
        if (current != null) {
            merged.putAll(current);
        }
        merged.putAll(add);
        return merged;
    }

    private static ProtocolMapperRepresentation orgMapper(String orgId) {
        ProtocolMapperRepresentation mapper = new ProtocolMapperRepresentation();
        mapper.setName("app_org_id");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("oidc-hardcoded-claim-mapper");
        mapper.setConfig(
                Map.of(
                        "claim.name", "app_org_id",
                        "claim.value", orgId,
                        "jsonType.label", "String",
                        "access.token.claim", "true",
                        "id.token.claim", "false",
                        "userinfo.token.claim", "false"));
        return mapper;
    }

    private static ClientResource client(RealmResource resource, String clientId) {
        List<ClientRepresentation> found = resource.clients().findByClientId(clientId);
        if (found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application introuvable");
        }
        return resource.clients().get(found.get(0).getId());
    }

    private RealmResource realm() {
        Keycloak client = keycloak.getIfAvailable();
        if (client == null) {
            throw unavailable();
        }
        return client.realm(realm);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "OAUTH_DIRECTORY_UNAVAILABLE: le serveur d'autorisation ne répond pas, réessayez"
                        + " plus tard.");
    }
}
