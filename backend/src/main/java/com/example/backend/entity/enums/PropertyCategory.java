package com.example.backend.entity.enums;

import java.util.Optional;

/**
 * Catégories de bien proposées à la saisie. La colonne {@code annonce.category} reste un texte
 * libre (d'anciennes annonces portent d'autres valeurs) : cette liste sert à savoir quelles
 * caractéristiques ont un sens, pas à refuser une valeur.
 */
public enum PropertyCategory {
    APARTMENT(true),
    HOUSE(true),
    VILLA(true),
    RIAD(true),
    STUDIO(true),
    DUPLEX(true),
    LAND(false),
    OFFICE(false),
    COMMERCIAL(false),
    WAREHOUSE(false),
    FARM(false);

    private final boolean residential;

    PropertyCategory(boolean residential) {
        this.residential = residential;
    }

    /** Logement : pièces et chambres sont attendues. */
    public boolean isResidential() {
        return residential;
    }

    public static Optional<PropertyCategory> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
