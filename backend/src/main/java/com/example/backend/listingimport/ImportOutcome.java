package com.example.backend.listingimport;

/** Ce qu'une ligne d'un fichier importé devient (SF-31, EX-QDD-001). */
public enum ImportOutcome {
    /** Une fiche nouvelle. */
    CREATED,
    /** Une fiche déjà connue, complétée (ou remplacée) par la ligne. */
    COMPLETED,
    /** Rien n'est écrit : la fiche existe déjà et la ligne n'apporte rien, ou l'agent l'ignore. */
    IGNORED,
    /** La ligne ne passe pas les contrôles ; la raison est donnée. */
    REFUSED;

    public String label() {
        return switch (this) {
            case CREATED -> "Créée";
            case COMPLETED -> "Complétée";
            case IGNORED -> "Ignorée";
            case REFUSED -> "Refusée";
        };
    }
}
