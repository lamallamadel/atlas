package com.example.backend.listingimport;

import java.util.List;

/**
 * Feuille lue depuis un fichier importé : en-têtes (première ligne non vide) et lignes de données,
 * cellules en texte. {@code firstDataRow} est le numéro de ligne du tableur (à partir de 1) de la
 * première ligne de données, pour que les erreurs citent la ligne que l'agence voit.
 */
public record ImportTable(
        List<String> headers,
        List<List<String>> rows,
        int firstDataRow,
        String sheet,
        List<Sheet> sheets) {

    /**
     * Feuille d'un classeur (SF-31, EX-QDD-004) : nom et nombre de lignes remplies, en-tête compris
     * ; 0 = feuille vide.
     */
    public record Sheet(String name, int filledRows) {}

    public ImportTable(List<String> headers, List<List<String>> rows, int firstDataRow) {
        this(headers, rows, firstDataRow, null, List.of());
    }

    ImportTable inSheet(String name, List<Sheet> all) {
        return new ImportTable(headers, rows, firstDataRow, name, all);
    }

    /** Valeur de la cellule, ou {@code null} si la colonne manque sur cette ligne ou est vide. */
    public static String cell(List<String> row, Integer column) {
        if (column == null || column < 0 || column >= row.size()) {
            return null;
        }
        String value = row.get(column);
        if (value == null) {
            return null;
        }
        String trimmed = value.replace(' ', ' ').strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
