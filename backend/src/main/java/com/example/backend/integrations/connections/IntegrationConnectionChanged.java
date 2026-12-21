package com.example.backend.integrations.connections;

/**
 * Publié quand une connexion est reliée, fermée ou à synchroniser, pour que le produit concerné
 * réagisse (synchronisation, retrait des événements poussés, effacement de ce qui a été rattaché
 * quand {@code purge} est vrai, EX-INT-010). Les écouteurs travaillent après commit.
 */
public record IntegrationConnectionChanged(
        Change change,
        Long connectionId,
        String orgId,
        String userId,
        IntegrationProvider provider,
        IntegrationProduct product,
        boolean purge) {

    public enum Change {
        CONNECTED,
        DISCONNECTED,
        /** Le propriétaire demande une synchronisation maintenant. */
        SYNC_REQUESTED
    }

    static IntegrationConnectionChanged of(Change change, IntegrationConnection c, boolean purge) {
        return new IntegrationConnectionChanged(
                change,
                c.getId(),
                c.getOrgId(),
                c.getUserId(),
                c.getProvider(),
                c.getProduct(),
                purge);
    }
}
