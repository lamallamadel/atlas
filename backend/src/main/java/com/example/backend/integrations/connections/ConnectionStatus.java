package com.example.backend.integrations.connections;

/** Cycle de vie d'une connexion (SF-15 § 5). */
public enum ConnectionStatus {
    /** Connectée ; les synchronisations partent. */
    CONNECTEE,
    /** Connectée, mais l'éditeur n'a pas accordé toutes les autorisations demandées. */
    INCOMPLETE,
    /** Erreurs passagères répétées depuis plus de 24 h : « Synchronisation en retard ». */
    EN_ERREUR,
    /** Autorisation retirée ou renouvellement refusé : synchronisations arrêtées. */
    A_RECONNECTER,
    /** Plus de jeton : « Non connectée ». */
    DECONNECTEE,
    /** Application suspendue par l'équipe Atlas : rien ne part, l'état d'avant est gardé. */
    SUSPENDUE;

    /** Les synchronisations peuvent partir dans cet état. */
    public boolean syncs() {
        return this == CONNECTEE || this == INCOMPLETE || this == EN_ERREUR;
    }
}
