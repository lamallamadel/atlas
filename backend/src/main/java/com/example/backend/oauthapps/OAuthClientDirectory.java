package com.example.backend.oauthapps;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Serveur d'autorisation où vit le client OAuth d'une application (Keycloak, D-OAU-01). Atlas garde
 * la fiche de l'application ; l'annuaire garde le client, son secret et les jetons.
 */
public interface OAuthClientDirectory {

    /** Ce qu'Atlas impose au client : adresses de retour exactes, portées, agence. */
    record ClientSpec(
            String clientId,
            String orgId,
            String name,
            String description,
            List<String> redirectUris,
            Set<OAuthScope> scopes,
            OAuthAppKind kind,
            String agencyName,
            boolean membersAllowed) {

        /**
         * Sans agence nommée ni membres permis : l'écran d'accord n'affiche alors aucune mention
         * d'application privée (assistants MCP).
         */
        public ClientSpec(
                String clientId,
                String orgId,
                String name,
                String description,
                List<String> redirectUris,
                Set<OAuthScope> scopes,
                OAuthAppKind kind) {
            this(clientId, orgId, name, description, redirectUris, scopes, kind, null, true);
        }
    }

    /** EX-OAU-003 : l'ancien secret vaut encore ce temps après un nouveau. */
    Duration PREVIOUS_SECRET_GRACE = Duration.ofHours(24);

    /**
     * Crée le client confidentiel (PKCE S256 imposé, consentement demandé, compte de service pour
     * le mode serveur à serveur) et renvoie son secret, à montrer une seule fois. 503 si l'annuaire
     * ne répond pas ; dans ce cas, aucun client ne reste.
     *
     * <p>Pour un assistant ({@link OAuthAppKind#MCP}), le client est public : ni secret ({@code
     * null}), ni compte de service, et ses jetons sont destinés au seul serveur MCP ({@code aud}).
     */
    String create(ClientSpec spec);

    /** Met à jour nom, adresses de retour et portées. 503 si l'annuaire ne répond pas. */
    void update(ClientSpec spec);

    /**
     * Nouveau secret. L'ancien vaut encore {@code previousValidFor} (EX-OAU-003), ou cesse aussitôt
     * de valoir avec {@link Duration#ZERO}. 503 si l'annuaire ne répond pas.
     */
    String rotateSecret(String clientId, Duration previousValidFor);

    /** L'ancien secret cesse aussitôt de valoir. 503 si l'annuaire ne répond pas. */
    void endPreviousSecret(String clientId);

    /** Supprime le client (ses jetons cessent de valoir) ; ne lève rien. */
    void delete(String clientId);

    /**
     * Retire l'accord d'un membre : consentement et jetons de renouvellement de ce client
     * (EX-OAU-019). Ne lève rien ; Atlas refuse déjà les jetons de l'accord retiré.
     */
    void revokeMember(String clientId, String subject);

    /** Ouvre ou ferme le mode serveur à serveur (compte de service) du client. Ne lève rien. */
    void setAgencyAccess(String clientId, boolean enabled);
}
