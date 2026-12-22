package com.example.backend.accounting;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Efface une agence de test dont les données ont été réellement validées (tests de la file
 * comptable). Sur PostgreSQL, les triggers de V212 refusent d'effacer un document émis : ils sont
 * suspendus le temps du nettoyage, puis rétablis.
 */
final class AccountingTestAgency {

    private AccountingTestAgency() {}

    static void delete(JdbcTemplate jdbc, String orgId) {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        boolean postgres = isPostgres(jdbc);
        if (postgres) {
            jdbc.execute("ALTER TABLE fee_invoice_request DISABLE TRIGGER USER");
            jdbc.execute("ALTER TABLE fee_invoice_line DISABLE TRIGGER USER");
        }
        try {
            deleteRows(jdbc, orgId, tables);
        } finally {
            if (postgres) {
                jdbc.execute("ALTER TABLE fee_invoice_request ENABLE TRIGGER USER");
                jdbc.execute("ALTER TABLE fee_invoice_line ENABLE TRIGGER USER");
            }
        }
    }

    private static boolean isPostgres(JdbcTemplate jdbc) {
        String product =
                jdbc.execute(
                        (java.sql.Connection c) -> c.getMetaData().getDatabaseProductName());
        return product != null && product.toLowerCase(Locale.ROOT).contains("postgres");
    }

    private static void deleteRows(JdbcTemplate jdbc, String orgId, List<String> tables) {
        // Des lignes d'une même table se citent (dépendance, avoir) : H2 contrôle ligne par ligne.
        jdbc.update("UPDATE accounting_outbox SET depends_on_id = NULL WHERE org_id = ?", orgId);
        jdbc.update(
                "UPDATE fee_invoice_request SET credited_request_id = NULL WHERE org_id = ?",
                orgId);
        Map<String, String> blocked = new TreeMap<>();
        for (int pass = 0; pass < 8; pass++) {
            blocked.clear();
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", orgId);
                } catch (DataAccessException stillReferenced) {
                    blocked.put(table, stillReferenced.getMostSpecificCause().getMessage());
                }
            }
            if (blocked.isEmpty()) {
                return;
            }
        }
        throw new IllegalStateException("Agence de test non effacée : " + blocked);
    }
}
