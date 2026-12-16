package com.example.backend.entity.enums;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Catégories de bien proposées à la saisie. La colonne {@code annonce.category} reste un texte
 * libre (d'anciennes annonces portent d'autres valeurs) : cette liste sert à savoir quelles
 * caractéristiques ont un sens, pas à refuser une valeur.
 */
public enum PropertyCategory {
    APARTMENT(true, "appartement"),
    HOUSE(true, "maison"),
    VILLA(true, "villa"),
    RIAD(true, "riad"),
    STUDIO(true, "studio"),
    DUPLEX(true, "duplex"),
    LAND(false, "terrain"),
    OFFICE(false, "bureau"),
    COMMERCIAL(false, "local commercial", "commercial"),
    WAREHOUSE(false, "entrepôt", "entrepot"),
    FARM(false, "ferme");

    private final boolean residential;

    /** Libellés français que d'anciennes annonces et la démo stockent à la place du code. */
    private final List<String> labels;

    PropertyCategory(boolean residential, String... labels) {
        this.residential = residential;
        this.labels = List.of(labels);
    }

    /**
     * Valeurs (en minuscules) qui désignent la même catégorie que {@code value} : le code et ses
     * libellés. Une valeur inconnue ne désigne qu'elle-même.
     */
    public static Set<String> spellings(String value) {
        String v = value.trim().toLowerCase(Locale.ROOT);
        for (PropertyCategory c : values()) {
            if (c.name().equalsIgnoreCase(v) || c.labels.contains(v)) {
                Set<String> out = new LinkedHashSet<>(c.labels);
                out.add(c.name().toLowerCase(Locale.ROOT));
                return out;
            }
        }
        return Set.of(v);
    }

    /** Nom français, en minuscules. */
    public String getLabel() {
        return labels.get(0);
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
