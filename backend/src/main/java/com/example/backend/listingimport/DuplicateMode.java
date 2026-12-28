package com.example.backend.listingimport;

import java.util.Locale;

/**
 * Que faire d'une ligne qui correspond à une fiche déjà connue (SF-31, EX-QDD-003). « Compléter »
 * par défaut : seuls les champs vides de la fiche existante sont remplis. « Remplacer » écrit les
 * valeurs du fichier, mais une cellule vide n'efface jamais une valeur ; réservé à l'administrateur
 * (Q-QDD-03). « Autre personne » crée une fiche de plus quand l'agent sait que ce n'est pas la même
 * personne (SF-03, EX-CRM-041 : l'agent décide pour chaque doublon).
 */
public enum DuplicateMode {
    COMPLETE,
    IGNORE,
    REPLACE,
    CREATE;

    public static DuplicateMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return COMPLETE;
        }
        try {
            return valueOf(raw.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Choix des doublons inconnu : COMPLETE, IGNORE, REPLACE ou CREATE.");
        }
    }
}
