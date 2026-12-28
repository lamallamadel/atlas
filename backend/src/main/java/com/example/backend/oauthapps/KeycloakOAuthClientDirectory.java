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
 * Clients OAuth des applications d'agence dans Keycloak (SF-28, D-OAU-01). Les portées sont les «
 * client scopes » créés par {@code keycloak-realm-hardening.sh} ; l'agence de l'application part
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

    private static final String MEMBER_ORG_CLAIM = "org_id";

    /** Agence d'une application privée, nommée sur l'écran d'accord. */
    static final String AGENCY_ATTRIBUTE = "atlas.private.agency";

    /** « false » : l'écran d'accord dit que l'administrateur n'a pas permis l'application. */
    static final String MEMBERS_ATTRIBUTE = "atlas.members.allowed";

    /**
     * Portées du realm toujours présentes : rôles et nom du membre ({@code preferred_username}
     * reconnaît aussi le compte de service). Il faut les nommer : Keycloak n'ajoute plus les
     * portées par défaut du realm à un client qui déclare des portées facultatives.
     */
    private static final List<String> IDENTITY_SCOPES = List.of("roles", "profile");

    private final ObjectProvider<Keycloak> keycloak;
    private final String realm;
    private final String mcpResourceUrl;

    KeycloakOAuthClientDirectory(
            ObjectProvider<Keycloak> keycloak,
            @Value("${keycloak.admin.realm:${keycloak.realm:myrealm}}") String realm,
            @Value("${atlas.mcp.resource-url}") String mcpResourceUrl) {
        this.keycloak = keycloak;
        this.realm = realm;
        this.mcpResourceUrl = mcpResourceUrl;
    }

    /** Le client complet, tel que Keycloak le crée. */
    static ClientRepresentation newClient(ClientSpec spec, String mcpResourceUrl) {
        boolean assistant = spec.kind() == OAuthAppKind.MCP;
        ClientRepresentation client = representation(spec);
        client.setProtocol("openid-connect");
        client.setPublicClient(assistant);
        if (!assistant) {
            client.setClientAuthenticatorType("client-secret");
        }
        client.setStandardFlowEnabled(true);
        client.setImplicitFlowEnabled(false);
        client.setDirectAccessGrantsEnabled(false);
        client.setServiceAccountsEnabled(!assistant);
        client.setConsentRequired(true);
        client.setFullScopeAllowed(false);
        client.setWebOrigins(List.of());
        List<ProtocolMapperRepresentation> mappers = new ArrayList<>();
        mappers.add(orgMapper(spec.orgId()));
        mappers.add(memberOrgMapper());
        if (assistant) {
            mappers.add(audienceMapper(mcpResourceUrl));
        }
        client.setProtocolMappers(mappers);
        client.setDefaultClientScopes(IDENTITY_SCOPES);
        return client;
    }

    /** Une application créée avant ce réglage le reçoit à sa première modification. */
    private static void addMemberOrgMapper(ClientResource client) {
        boolean present =
                client.getProtocolMappers().getMappers().stream()
                        .anyMatch(m -> MEMBER_ORG_CLAIM.equals(m.getName()));
        if (!present) {
            client.getProtocolMappers().createMapper(List.of(memberOrgMapper()));
        }
    }

    /**
     * Agence du membre qui se connecte (attribut {@code orgId} de son compte) : sans elle dans le
     * jeton, {@link OAuthCallerResolver} refuse tout appel fait au nom d'un membre.
     */
    private static ProtocolMapperRepresentation memberOrgMapper() {
        ProtocolMapperRepresentation mapper = new ProtocolMapperRepresentation();
        mapper.setName(MEMBER_ORG_CLAIM);
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("oidc-usermodel-attribute-mapper");
        mapper.setConfig(
                Map.of(
                        "user.attribute", "orgId",
                        "claim.name", MEMBER_ORG_CLAIM,
                        "jsonType.label", "String",
                        "access.token.claim", "true",
                        "id.token.claim", "false",
                        "userinfo.token.claim", "false"));
        return mapper;
    }

    /** Destinataire du jeton : le serveur MCP, et lui seul (R-MCP-02). */
    private static ProtocolMapperRepresentation audienceMapper(String resourceUrl) {
        ProtocolMapperRepresentation mapper = new ProtocolMapperRepresentation();
        mapper.setName("mcp_audience");
        mapper.setProtocol("openid-connect");
        mapper.setProtocolMapper("oidc-audience-mapper");
        mapper.setConfig(
                Map.of(
                        "included.custom.audience", resourceUrl,
                        "access.token.claim", "true",
                        "id.token.claim", "false"));
        return mapper;
    }

    @Override
    public String create(ClientSpec spec) {
        RealmResource resource = realm();
        ClientRepresentation client = newClient(spec, mcpResourceUrl);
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
            return spec.kind() == OAuthAppKind.MCP ? null : created.getSecret().getValue();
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
            addMemberOrgMapper(existing);
            List<String> before =
                    Objects.requireNonNullElse(current.getOptionalClientScopes(), List.of());
            Map<String, String> ids =
                    resource.clientScopes().findAll().stream()
                            .collect(
                                    Collectors.toMap(
                                            s -> s.getName(), s -> s.getId(), (a, b) -> a));
            // Une application créée avant ce réglage le reçoit à sa première modification.
            List<String> defaults =
                    Objects.requireNonNullElse(current.getDefaultClientScopes(), List.of());
            for (String name : IDENTITY_SCOPES) {
                if (!defaults.contains(name) && ids.containsKey(name)) {
                    existing.addDefaultClientScope(ids.get(name));
                }
            }
            for (String name : before) {
                if (!wanted.getOptionalClientScopes().contains(name) && ids.containsKey(name)) {
                    existing.removeOptionalClientScope(ids.get(name));
                }
            }
            for (String name : wanted.getOptionalClientScopes()) {
                if (before.contains(name)) {
                    continue;
                }
                if (!ids.containsKey(name)) {
                    // Sans cela Atlas croirait la portée posée et ne la redemanderait jamais.
                    log.warn("Portée {} absente du realm : lancer keycloak-realm-hardening", name);
                    throw unavailable();
                }
                existing.addOptionalClientScope(ids.get(name));
            }
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Client OAuth {} non mis à jour : {}", spec.clientId(), e.getMessage());
            throw unavailable();
        }
    }

    /**
     * Attributs que Keycloak (depuis la version 19, lu dans {@code OIDCClientSecretConfigWrapper}
     * et {@code ClientIdAndSecretAuthenticator} de la 24.0.5) consulte quand le secret présenté
     * n'est pas le courant : l'ancien secret vaut jusqu'à la date de fin, en secondes.
     */
    static final String ROTATED_SECRET = "client.secret.rotated";

    static final String ROTATED_CREATED = "client.secret.rotated.creation.time";
    static final String ROTATED_EXPIRES = "client.secret.rotated.expiration.time";

    @Override
    public String rotateSecret(String clientId, java.time.Duration previousValidFor) {
        try {
            ClientResource client = client(realm(), clientId);
            String previous = client.getSecret().getValue();
            String fresh = client.generateNewSecret().getValue();
            ClientRepresentation current = client.toRepresentation();
            current.setAttributes(
                    merge(
                            current.getAttributes(),
                            rotatedAttributes(
                                    previous,
                                    java.time.Instant.now().getEpochSecond(),
                                    previousValidFor)));
            client.update(current);
            return fresh;
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Nouveau secret refusé pour {} : {}", clientId, e.getMessage());
            throw unavailable();
        }
    }

    @Override
    public void endPreviousSecret(String clientId) {
        try {
            ClientResource client = client(realm(), clientId);
            ClientRepresentation current = client.toRepresentation();
            current.setAttributes(merge(current.getAttributes(), rotatedAttributes(null, 0, null)));
            client.update(current);
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Ancien secret de {} non coupé : {}", clientId, e.getMessage());
            throw unavailable();
        }
    }

    /**
     * L'ancien secret et ses dates ; sans secret ni durée, des valeurs vides : Keycloak ne garde
     * alors plus d'ancien secret valable.
     */
    static Map<String, String> rotatedAttributes(
            String previous, long nowSeconds, java.time.Duration validFor) {
        if (previous == null
                || previous.isBlank()
                || validFor == null
                || validFor.isZero()
                || validFor.isNegative()) {
            return Map.of(ROTATED_SECRET, "", ROTATED_CREATED, "", ROTATED_EXPIRES, "");
        }
        return Map.of(
                ROTATED_SECRET,
                previous,
                ROTATED_CREATED,
                Long.toString(nowSeconds),
                ROTATED_EXPIRES,
                Long.toString(nowSeconds + validFor.toSeconds()));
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
        Map<String, String> attributes = new java.util.HashMap<>();
        attributes.put("pkce.code.challenge.method", "S256");
        attributes.put("post.logout.redirect.uris", "-");
        // Jeton d'accès de 15 min (D-OAU-08) ; rotation des jetons de renouvellement réglée
        // pour tout le realm (revokeRefreshToken).
        attributes.put("access.token.lifespan", "900");
        if (spec.kind() == OAuthAppKind.SERVER) {
            // Lus par login-oauth-grant.ftl du thème Atlas (EX-OAU-006, EX-OAU-009).
            attributes.put(AGENCY_ATTRIBUTE, Objects.requireNonNullElse(spec.agencyName(), ""));
            attributes.put(MEMBERS_ATTRIBUTE, Boolean.toString(spec.membersAllowed()));
        }
        client.setAttributes(attributes);
        client.setOptionalClientScopes(spec.scopes().stream().map(OAuthScope::value).toList());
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
