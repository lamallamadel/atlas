package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V231 sur une base déjà remplie : ce que seul le dossier portait passe sur la fiche. */
class DossierIdentityMigrationTest {

    private final DriverManagerDataSource db =
            new DriverManagerDataSource(
                    "jdbc:h2:mem:v231;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
                            + "DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
                    "sa",
                    "");
    private final JdbcTemplate jdbc = new JdbcTemplate(db);

    @Test
    void identityMovesToThePerson_andNothingIsLost() {
        migrate("230");
        jdbc.update(
                "INSERT INTO lead (org_id, name, created_at, updated_at) VALUES ('A', 'Périmé',"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        dossier("CRM_LEAD_BUY", "'Nadia'", "'0611'", "'n@ex.ma'", "(SELECT MAX(id) FROM lead)");
        dossier("CRM_LEAD_RENT", "'Omar'", "'0622'", "NULL", "NULL");
        dossier("CRM_MANDATE_SALE", "'Samira'", "'0633'", "NULL", "NULL");
        dossier("CRM_MANDATE_RENT", "'Bien confié à l''agence'", "NULL", "NULL", "NULL");

        migrate("231");

        assertThat(identities("CRM_LEAD_BUY"))
                .containsEntry("n", "Nadia")
                .containsEntry("p", "0611")
                .containsEntry("e", "n@ex.ma");
        assertThat(identities("CRM_LEAD_RENT"))
                .containsEntry("n", "Omar")
                .containsEntry("p", "0622");
        assertThat(identities("CRM_MANDATE_SALE"))
                .containsEntry("n", "Samira")
                .containsEntry("p", "0633");
        assertThat(identities("CRM_MANDATE_RENT")).containsEntry("n", "Bien confié à l'agence");
        assertThat(count("lead")).isEqualTo(2);
        assertThat(count("contact")).isEqualTo(1);
    }

    private void migrate(String version) {
        Flyway.configure()
                .dataSource(db)
                .locations("classpath:db/migration")
                .placeholders(Map.of("json_type", "JSON"))
                .target(version)
                .load()
                .migrate();
    }

    private void dossier(String type, String name, String phone, String email, String lead) {
        jdbc.update(
                "INSERT INTO dossier (org_id, case_type, status, lead_name, lead_phone, lead_email,"
                        + " lead_id, created_at, updated_at) VALUES ('A', '"
                        + type
                        + "', 'NEW', "
                        + String.join(", ", name, phone, email, lead)
                        + ", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
    }

    private Map<String, Object> identities(String type) {
        return jdbc.queryForMap(
                "SELECT "
                        + DossierIdentity.of(DossierIdentity.NAME, "d")
                        + " AS n, "
                        + DossierIdentity.of(DossierIdentity.PHONE, "d")
                        + " AS p, "
                        + DossierIdentity.of(DossierIdentity.EMAIL, "d")
                        + " AS e FROM dossier d WHERE d.case_type = ?",
                type);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
