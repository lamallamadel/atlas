package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V231 sur une base déjà remplie : ce que seul le dossier portait passe sur la fiche. */
class DossierIdentityMigrationTest {

    private final DriverManagerDataSource db =
            new DriverManagerDataSource(
                    "jdbc:h2:mem:"
                            + java.util.UUID.randomUUID()
                            + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;"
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

    @Test
    void partiesMoveToTheirContact() {
        migrate("231");
        jdbc.update(
                "INSERT INTO lead (org_id, name, phone, created_at, updated_at) VALUES ('B',"
                        + " 'Nadia', '0611', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        jdbc.update(
                "INSERT INTO dossier (org_id, case_type, status, lead_id, created_at, updated_at)"
                        + " SELECT 'B', 'CRM_LEAD_BUY', 'NEW', MAX(id), CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP FROM lead");
        party("BUYER", "'nadia'", "NULL", "'2 rue Atlas'");
        party("BUYER", "'Karim'", "'0611'", "NULL");
        party("NOTARY", "'Me Alami'", "'0699'", "NULL");

        migrate("232");

        assertThat(jdbc.queryForObject("SELECT address FROM lead WHERE org_id = 'B'", String.class))
                .isEqualTo("2 rue Atlas");
        assertThat(
                        jdbc.queryForList(
                                "SELECT c.display_name FROM partie_prenante p LEFT JOIN contact c"
                                    + " ON c.id = p.contact_id WHERE p.org_id = 'B' ORDER BY p.id",
                                String.class))
                .as("la personne du lead n'a pas encore de contact, les autres ont le leur")
                .containsExactly(null, "Karim", "Me Alami");
    }

    @Test
    void oneRoleAndRealLinksToTheDossier() {
        migrate("235");
        String now = ", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)";
        for (String name : new String[] {"Nadia", "Karim", "Me Alami"}) {
            jdbc.update(
                    "INSERT INTO contact (org_id, display_name, confidential, created_at,"
                            + " updated_at) VALUES ('C', ?, FALSE"
                            + now,
                    name);
        }
        jdbc.update(
                "INSERT INTO opportunity (org_id, kind, created_at, updated_at) VALUES ('C',"
                        + " 'PURCHASE'"
                        + now);
        jdbc.update(
                "INSERT INTO dossier (org_id, status, opportunity_id, created_at, updated_at)"
                        + " SELECT 'C', 'QUALIFIED', MAX(id), CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP FROM opportunity");
        for (String[] r :
                new String[][] {{"Nadia", "BUYER"}, {"Karim", "BUYER"}, {"Me Alami", "NOTARY"}}) {
            jdbc.update(
                    "INSERT INTO contact_opportunity (org_id, contact_id, opportunity_id, role,"
                            + " created_at, updated_at) SELECT 'C', c.id, (SELECT MAX(id) FROM"
                            + " opportunity), ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM contact"
                            + " c WHERE c.org_id = 'C' AND c.display_name = ?",
                    r[1],
                    r[0]);
        }

        migrate("236");

        assertThat(
                        jdbc.queryForObject(
                                "SELECT case_type FROM dossier WHERE org_id = 'C'", String.class))
                .isEqualTo("CRM_LEAD_BUY");
        assertThat(
                        jdbc.queryForList(
                                "SELECT c.display_name FROM contact_opportunity co JOIN contact c"
                                        + " ON c.id = co.contact_id WHERE co.org_id = 'C'",
                                String.class))
                .as("l'affaire ne garde que sa personne principale")
                .containsExactly("Nadia");
        assertThat(
                        jdbc.queryForList(
                                "SELECT CONCAT(c.display_name, ' ', p.role) FROM partie_prenante p"
                                        + " JOIN contact c ON c.id = p.contact_id WHERE p.org_id ="
                                        + " 'C' ORDER BY p.id",
                                String.class))
                .as("les autres rôles ne sont pas perdus")
                .containsExactlyInAnyOrder("Karim BUYER", "Me Alami NOTARY");
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO closing_condition (org_id, dossier_id, code,"
                                                + " label, party, status, position, remind_client,"
                                                + " reminder_count, created_at,"
                                                + " updated_at)"
                                                + " SELECT 'D', MAX(id), 'X', 'X', 'BUYER',"
                                                + " 'PENDING', 1, FALSE, 0, CURRENT_TIMESTAMP,"
                                                + " CURRENT_TIMESTAMP FROM dossier"))
                .as("une autre agence ne peut pas s'y rattacher")
                .hasMessageContainingAll("closing_condition", "org_id")
                .hasStackTraceContaining("fk_closing_condition_dossier");
    }

    private void party(String role, String name, String phone, String address) {
        jdbc.update(
                "INSERT INTO partie_prenante (org_id, dossier_id, role, name, phone, address,"
                        + " created_at, updated_at) SELECT 'B', MAX(id), '"
                        + role
                        + "', "
                        + String.join(", ", name, phone, address)
                        + ", CURRENT_TIMESTAMP, CURRENT_TIMESTAMP FROM dossier");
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
