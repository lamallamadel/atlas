package com.example.backend.listingimport;

import java.util.List;

/** Ce que l'écran montre avant l'import : colonnes, exemples et correspondance proposée. */
public record ListingImportPreview(
        String filename, int totalRows, List<Column> columns, List<Field> fields) {

    /** Colonne du fichier : en-tête, jusqu'à 3 valeurs d'exemple, champ proposé (ou null). */
    public record Column(int index, String header, List<String> samples, String suggestedField) {}

    /** Champ de l'application qu'une colonne peut remplir. */
    public record Field(String key, String label, boolean required) {}
}
