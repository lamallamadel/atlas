package com.example.backend.listingimport;

import java.util.List;

/**
 * Ce que l'écran montre avant l'import : colonnes, exemples et correspondance proposée. Pour un
 * classeur, {@code sheets} liste ses feuilles et {@code sheet} celle qui est lue ; l'agent choisit
 * s'il y en a plusieurs (SF-31, EX-QDD-004).
 */
public record ListingImportPreview(
        String filename,
        int totalRows,
        List<Column> columns,
        List<Field> fields,
        String sheet,
        List<ImportTable.Sheet> sheets) {

    public ListingImportPreview(
            String filename, int totalRows, List<Column> columns, List<Field> fields) {
        this(filename, totalRows, columns, fields, null, List.of());
    }

    /** Colonnes du fichier avec, pour chacune, le champ proposé par {@code suggest}. */
    static ListingImportPreview of(
            String filename,
            ImportTable table,
            java.util.function.Function<String, String> suggest,
            List<Field> fields) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        List<Column> columns = new java.util.ArrayList<>();
        for (int c = 0; c < table.headers().size(); c++) {
            List<String> samples = new java.util.ArrayList<>();
            for (List<String> row : table.rows()) {
                String v = ImportTable.cell(row, c);
                if (v != null) {
                    samples.add(v.length() > 80 ? v.substring(0, 80) + "…" : v);
                }
                if (samples.size() == 3) break;
            }
            String f = suggest.apply(table.headers().get(c));
            columns.add(
                    new Column(
                            c,
                            table.headers().get(c),
                            samples,
                            f == null || !taken.add(f) ? null : f));
        }
        int filled = (int) table.rows().stream().filter(r -> !ImportFileReader.isBlank(r)).count();
        return new ListingImportPreview(
                filename, filled, columns, fields, table.sheet(), table.sheets());
    }

    /** Colonne du fichier : en-tête, jusqu'à 3 valeurs d'exemple, champ proposé (ou null). */
    public record Column(int index, String header, List<String> samples, String suggestedField) {}

    /** Champ de l'application qu'une colonne peut remplir. */
    public record Field(String key, String label, boolean required) {}
}
