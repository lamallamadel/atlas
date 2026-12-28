package com.example.backend.oauthapps;

import java.util.Set;

/**
 * Application qui appelle l'API publique avec un jeton : pour un membre ({@code subject}) ou pour
 * l'agence (mode serveur à serveur, {@code subject} nul).
 */
public record OAuthCaller(
        OAuthApp app, OAuthGrant grant, Set<OAuthScope> scopes, String signature) {

    /** Attribut de requête : portées effectives du jeton ({@code Set<OAuthScope>}). */
    public static final String SCOPES_ATTRIBUTE = "oauthScopes";

    public static final String APP_ATTRIBUTE = "oauthAppId";
    public static final String GRANT_ATTRIBUTE = "oauthGrantId";

    /** Attribut de requête : signature des écritures (« Nom via « appli » »…). */
    public static final String AUTHOR_ATTRIBUTE = "apiAuthor";

    /**
     * Limite par minute d'une application dans son agence (EX-OAU-020) quand le plafond de l'agence
     * n'est pas connu, et des assistants MCP ; sinon celui d'une clé (600 au palier Réseau).
     */
    public static final int REQUESTS_PER_MINUTE = 60;

    public boolean forMember() {
        return grant.getSubject() != null;
    }

    /** Refus d'un jeton : statut HTTP, code et message en français. */
    public static final class Refusal extends RuntimeException {
        private final int status;
        private final String code;

        public Refusal(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }
    }
}
