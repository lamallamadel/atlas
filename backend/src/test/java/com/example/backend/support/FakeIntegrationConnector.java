package com.example.backend.support;

import com.example.backend.integrations.connections.IntegrationAuthException;
import com.example.backend.integrations.connections.IntegrationConnector;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Éditeur factice pour les tests du socle des intégrations (SF-15) : Notion, produit {@code NOTES}.
 * Aucun appel réseau ; chaque test règle ce que l'éditeur répond ({@link #reset} avant chaque
 * test).
 */
@Component
public class FakeIntegrationConnector implements IntegrationConnector {

    public static final String SCOPE_READ = "lecture";
    public static final String SCOPE_WRITE = "ecriture";

    public boolean configured;
    public String accountId;
    public String grantedScopes;
    public boolean refuseExchange;
    public RuntimeException refreshFailure;
    public RuntimeException revokeFailure;
    public RuntimeException accountFailure;
    public int accountCalls;
    public final List<String> revoked = new ArrayList<>();
    public int refreshCalls;

    public FakeIntegrationConnector() {
        reset();
    }

    public void reset() {
        configured = true;
        accountId = "compte@exemple.ma";
        grantedScopes = SCOPE_READ + " " + SCOPE_WRITE;
        refuseExchange = false;
        refreshFailure = null;
        revokeFailure = null;
        accountFailure = null;
        accountCalls = 0;
        revoked.clear();
        refreshCalls = 0;
    }

    @Override
    public IntegrationProvider provider() {
        return IntegrationProvider.NOTION;
    }

    @Override
    public IntegrationProduct product() {
        return IntegrationProduct.NOTES;
    }

    @Override
    public boolean configured() {
        return configured;
    }

    @Override
    public List<String> requiredScopes() {
        return List.of(SCOPE_READ, SCOPE_WRITE);
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        return "https://editeur.test/autoriser?state=" + state + "&redirect_uri=" + redirectUri;
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        if (refuseExchange) {
            throw new IntegrationAuthException("invalid_grant");
        }
        return new Tokens("acces-" + code, "renouvellement-" + code, 3600, grantedScopes);
    }

    @Override
    public Tokens refresh(String refreshToken) {
        refreshCalls++;
        if (refreshFailure != null) {
            throw refreshFailure;
        }
        return new Tokens("acces-renouvele-" + refreshCalls, null, 3600, null);
    }

    @Override
    public Account account(String accessToken) {
        accountCalls++;
        if (accountFailure != null) {
            throw accountFailure;
        }
        return new Account(accountId, "Espace " + accountId);
    }

    @Override
    public void revoke(String token) {
        if (revokeFailure != null) {
            throw revokeFailure;
        }
        revoked.add(token);
    }
}
