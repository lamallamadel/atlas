package com.example.backend.oauthapps;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Annuaire factice des profils sans Keycloak ({@code atlas.security.mock-auth-enabled=true}) :
 * garde les clients en mémoire. Aucun jeton n'en sort.
 */
@Component
@ConditionalOnProperty(name = "atlas.security.mock-auth-enabled", havingValue = "true")
class MockOAuthClientDirectory implements OAuthClientDirectory {

    private static final Logger log = LoggerFactory.getLogger(MockOAuthClientDirectory.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, ClientSpec> clients = new ConcurrentHashMap<>();
    private final java.util.Set<String> withSecret = ConcurrentHashMap.newKeySet();
    private final java.util.Set<String> revoked = ConcurrentHashMap.newKeySet();
    private final Map<String, Boolean> agencyAccess = new ConcurrentHashMap<>();
    private final Map<String, java.time.Duration> previousSecret = new ConcurrentHashMap<>();

    @Override
    public String create(ClientSpec spec) {
        clients.put(spec.clientId(), spec);
        log.info("Client OAuth factice {} créé", spec.clientId());
        if (spec.kind() == OAuthAppKind.MCP) {
            return null;
        }
        withSecret.add(spec.clientId());
        return secret();
    }

    boolean hasSecret(String clientId) {
        return withSecret.contains(clientId);
    }

    @Override
    public void update(ClientSpec spec) {
        clients.put(spec.clientId(), spec);
    }

    @Override
    public String rotateSecret(String clientId, java.time.Duration previousValidFor) {
        previousSecret.put(clientId, previousValidFor);
        return secret();
    }

    @Override
    public void endPreviousSecret(String clientId) {
        previousSecret.put(clientId, java.time.Duration.ZERO);
    }

    /** Durée de validité laissée à l'ancien secret au dernier renouvellement. */
    java.time.Duration previousSecret(String clientId) {
        return previousSecret.get(clientId);
    }

    @Override
    public void delete(String clientId) {
        clients.remove(clientId);
    }

    @Override
    public void revokeMember(String clientId, String subject) {
        revoked.add(clientId + "|" + subject);
    }

    @Override
    public void setAgencyAccess(String clientId, boolean enabled) {
        agencyAccess.put(clientId, enabled);
    }

    boolean wasRevoked(String clientId, String subject) {
        return revoked.contains(clientId + "|" + subject);
    }

    Boolean agencyAccess(String clientId) {
        return agencyAccess.get(clientId);
    }

    ClientSpec get(String clientId) {
        return clients.get(clientId);
    }

    private static String secret() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
