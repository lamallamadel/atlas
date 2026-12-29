package com.example.backend.integrations.connections;

/**
 * Message de service sur une connexion (SF-15 § 10), envoyé après commit par {@link
 * IntegrationNoticeSender}. {@code userId} vide : connexion d'agence, ses administrateurs sont
 * prévenus.
 */
public record IntegrationNotice(
        Kind kind,
        String orgId,
        String userId,
        IntegrationProvider provider,
        IntegrationProduct product) {

    public enum Kind {
        /** À reconnecter : in-app et e-mail, une fois par épisode. */
        RECONNECT,
        /** Synchronisation en retard depuis 24 h : in-app. */
        DELAYED,
        /** Application interdite par l'administrateur, connexion fermée : in-app. */
        FORBIDDEN,
        /**
         * Connexion d'agence reliée par un membre qui a quitté l'agence, toujours valide :
         * administrateurs, in-app et e-mail, une fois (R-INT-02).
         */
        LINKER_LEFT
    }

    public static IntegrationNotice of(Kind kind, IntegrationConnection c) {
        return new IntegrationNotice(
                kind, c.getOrgId(), c.getUserId(), c.getProvider(), c.getProduct());
    }
}
