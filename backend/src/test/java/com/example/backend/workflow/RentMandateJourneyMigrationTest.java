package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.service.RetiredStatusRepriseService;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * V273 sur une base déjà remplie (SF-03, EX-CRM-078 et EX-CRM-079) : les mandats de location en
 * cours reçoivent l'étape de leur nouveau parcours, étape par étape ; rien d'autre ne bouge ; le
 * script de retour rend à chacun l'étape qu'il avait.
 */
class RentMandateJourneyMigrationTest {

    private static final String RENT = DossierWorkflowCatalog.RENT_MANDATE;
    private static final String SALE = "CRM_MANDATE_SALE";
    private static final String STANDARD = "AGENCE-STANDARD";
    private static final String OWN = "AGENCE-SON-WORKFLOW";
    private static final String DRAFT = "AGENCE-BROUILLON";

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
    void eachRetiredStepGetsItsSuccessor_andNothingElseMoves() {
        migrate("272");
        // La correspondance vient du catalogue : la migration et le code ne peuvent pas diverger.
        for (String code : retired()) {
            dossier(STANDARD, RENT, code);
        }
        long listed = dossier(STANDARD, RENT, "CRM_LISTED");
        long won = dossier(STANDARD, RENT, "CRM_CLOSED_WON");
        long sale = dossier(STANDARD, SALE, "CRM_NEGOTIATION");
        // Agence au workflow publié et actif : elle le garde, ses dossiers aussi.
        workflow(OWN, RENT, true, true);
        long own = dossier(OWN, RENT, "CRM_COMPROMISE_SIGNED");
        // Un brouillon, ou un workflow d'un autre type, ne protège pas de la reprise.
        workflow(DRAFT, RENT, false, true);
        workflow(DRAFT, SALE, true, true);
        long draft = dossier(DRAFT, RENT, "CRM_OFFER_RECEIVED");

        migrate("273");

        for (String code : retired()) {
            String next = DossierWorkflowCatalog.successor(RENT, code).orElseThrow();
            Map<String, Object> row =
                    jdbc.queryForMap(
                            "SELECT d.status, d.status_code, h.from_code, h.to_code, h.from_status,"
                                    + " h.to_status, h.user_id, h.reason, h.org_id FROM dossier d"
                                    + " JOIN dossier_status_history h ON h.dossier_id = d.id WHERE"
                                    + " d.org_id = ? AND h.from_code = ?",
                            STANDARD,
                            code);
            assertThat(row)
                    .as(code)
                    .containsEntry("status_code", next)
                    .containsEntry("status", "APPOINTMENT")
                    .containsEntry("from_code", code)
                    .containsEntry("to_code", next)
                    .containsEntry("from_status", "APPOINTMENT")
                    .containsEntry("to_status", "APPOINTMENT")
                    .containsEntry("user_id", RetiredStatusRepriseService.ACTOR)
                    .containsEntry("reason", RetiredStatusRepriseService.REASON)
                    .containsEntry("org_id", STANDARD);
        }
        assertThat(code(listed)).isEqualTo("CRM_LISTED");
        assertThat(code(won)).isEqualTo("CRM_CLOSED_WON");
        assertThat(code(sale)).isEqualTo("CRM_NEGOTIATION");
        assertThat(code(own)).isEqualTo("CRM_COMPROMISE_SIGNED");
        assertThat(code(draft)).isEqualTo("CRM_APPLICATION_RECEIVED");
        assertThat(historyLines()).isEqualTo(retired().size() + 1);
        // Plus aucun mandat de location hors de son parcours, sauf ceux de l'agence à son workflow.
        assertThat(
                        jdbc.queryForList(
                                "SELECT org_id FROM dossier WHERE case_type = ? AND status_code IN"
                                        + " ('CRM_OFFER_RECEIVED', 'CRM_NEGOTIATION',"
                                        + " 'CRM_COMPROMISE_SIGNED')",
                                String.class,
                                RENT))
                .containsExactly(OWN);
    }

    @Test
    void theReturnScriptGivesEachDossierItsFormerStep_exceptTheOnesThatMovedSince() {
        migrate("272");
        long offer = dossier(STANDARD, RENT, "CRM_OFFER_RECEIVED");
        long negotiation = dossier(STANDARD, RENT, "CRM_NEGOTIATION");
        long compromise = dossier(STANDARD, RENT, "CRM_COMPROMISE_SIGNED");
        long moved = dossier(STANDARD, RENT, "CRM_OFFER_RECEIVED");
        migrate("273");
        // Depuis la reprise : un dossier a avancé, un autre est né dans le nouveau parcours.
        jdbc.update(
                "UPDATE dossier SET status_code = 'CRM_APPLICATION_COMPLETE' WHERE id = ?", moved);
        jdbc.update(
                "INSERT INTO dossier_status_history (org_id, dossier_id, from_status, to_status,"
                        + " from_code, to_code, user_id, transitioned_at, created_at) VALUES (?, ?,"
                        + " 'APPOINTMENT', 'APPOINTMENT', 'CRM_APPLICATION_RECEIVED',"
                        + " 'CRM_APPLICATION_COMPLETE', 'agent-amine', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                STANDARD,
                moved);
        long born = dossier(STANDARD, RENT, "CRM_APPLICATION_RECEIVED");

        ResourceDatabasePopulator back =
                new ResourceDatabasePopulator(
                        new ClassPathResource("db/retour/U273__Rent_mandate_journey.sql"));
        back.execute(db);

        assertThat(code(offer)).isEqualTo("CRM_OFFER_RECEIVED");
        assertThat(code(negotiation)).isEqualTo("CRM_NEGOTIATION");
        assertThat(code(compromise)).isEqualTo("CRM_COMPROMISE_SIGNED");
        // Ceux-là restent à traiter à la main : la requête de contrôle du script les liste.
        assertThat(code(moved)).isEqualTo("CRM_APPLICATION_COMPLETE");
        assertThat(code(born)).isEqualTo("CRM_APPLICATION_RECEIVED");
        assertThat(
                        jdbc.queryForList(
                                "SELECT dossier_id FROM dossier_status_history WHERE user_id = ?",
                                Long.class,
                                RetiredStatusRepriseService.ACTOR))
                .as("le journal ne garde que la reprise qui n'a pas été défaite")
                .containsExactly(moved);
    }

    private static List<String> retired() {
        return List.of(
                DossierWorkflowCatalog.OFFER_RECEIVED,
                DossierWorkflowCatalog.NEGOTIATION,
                DossierWorkflowCatalog.COMPROMISE_SIGNED);
    }

    private long dossier(String org, String caseType, String code) {
        String status =
                code.contains("WON")
                        ? "WON"
                        : code.contains("LISTED") ? "QUALIFIED" : "APPOINTMENT";
        jdbc.update(
                "INSERT INTO dossier (org_id, case_type, status, status_code, created_at,"
                        + " updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                org,
                caseType,
                status,
                code);
        return jdbc.queryForObject("SELECT MAX(id) FROM dossier", Long.class);
    }

    private void workflow(String org, String caseType, boolean active, boolean published) {
        jdbc.update(
                "INSERT INTO workflow_definition (org_id, name, case_type, version, is_active,"
                        + " is_published) VALUES (?, 'Règles de l''agence', ?, 1, ?, ?)",
                org,
                caseType,
                active,
                published);
    }

    private String code(long id) {
        return jdbc.queryForObject(
                "SELECT status_code FROM dossier WHERE id = ?", String.class, id);
    }

    private int historyLines() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM dossier_status_history", Integer.class);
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
}
