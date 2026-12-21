package com.example.backend.integrations.connections;

/**
 * Appelé par le socle juste avant de fermer une connexion d'un produit (déconnexion, membre parti,
 * application interdite, expiration), tant que ses jetons sont encore là : le produit peut retirer
 * ce qu'il a poussé chez l'éditeur et effacer ce qui dépend de la connexion. Au mieux : une erreur
 * est notée au journal et n'empêche jamais la fermeture.
 */
public interface IntegrationCloseHook {

    IntegrationProduct product();

    /** {@code purge} : le membre a demandé d'effacer aussi ce qui a été rattaché (EX-INT-010). */
    void beforeClose(IntegrationConnection connection, boolean purge);
}
