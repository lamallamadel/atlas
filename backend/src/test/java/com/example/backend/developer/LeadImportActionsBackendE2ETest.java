package com.example.backend.developer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Lot T4 : import de leads par fichier CSV ({@code POST /api/v1/leads/import}). Membres de
 * l'agence. Un lead importé est un dossier comme un autre : état initial du workflow, historique,
 * attribué à qui l'importe. Doublons de téléphone selon la stratégie choisie. Pas de module.
 */
@BackendE2ETest
class LeadImportActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-IMPORT-A";
    private static final String B = "ORG-IMPORT-B";
    private static final String HEADER = "name,phone,email,source,lead_source,notes,score\n";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private ResultActions importCsv(String org, String role, String name, String csv)
            throws Exception {
        return importCsv(org, role, name, csv, "SKIP");
    }

    private ResultActions importCsv(
            String org, String role, String name, String csv, String strategy) throws Exception {
        MockMultipartFile file =
                new MockMultipartFile(
                        "file", name, "text/csv", csv.getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(
                multipart("/api/v1/leads/import")
                        .file(file)
                        .param("mergeStrategy", strategy)
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role)));
    }

    private List<Map<String, Object>> dossiers(String org) {
        entityManager.flush();
        return jdbc.queryForList(
                "SELECT d.id, l.name AS lead_name, l.phone AS lead_phone, l.email AS lead_email,"
                        + " case_type, status, status_code, assigned_to, score FROM dossier d JOIN lead"
                        + " l ON l.id = d.lead_id WHERE d.org_id = ? ORDER BY l.name",
                org);
    }

    @Test
    void importedLeadsAreOrdinaryDossiers() throws Exception {
        importCsv(
                        A,
                        "MANAGER",
                        "leads.csv",
                        HEADER
                                + "Nadia"
                                + " Alami,+212600000001,nadia@exemple.ma,web,Salon,Appeler,40\n"
                                + "Karim Benali,+212600000002,,phone,,,\n")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(2))
                .andExpect(jsonPath("$.errorCount").value(0));

        List<Map<String, Object>> rows = dossiers(A);
        assertThat(rows).hasSize(2);
        for (Map<String, Object> d : rows) {
            assertThat(d.get("status_code")).as("état initial du workflow").isNotNull();
            assertThat(d.get("case_type")).isNotNull();
            assertThat(d.get("assigned_to")).isEqualTo("manager-" + A);
            Long id = ((Number) d.get("id")).longValue();
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM dossier_status_history WHERE dossier_id ="
                                            + " ?",
                                    Integer.class,
                                    id))
                    .as("historique de création")
                    .isEqualTo(1);
        }
        assertThat(rows.get(1).get("lead_email")).isEqualTo("nadia@exemple.ma");
        assertThat(rows.get(1).get("score")).isEqualTo(40);
    }

    @Test
    void badRowsAreReportedAndTheOthersImported() throws Exception {
        importCsv(
                        A,
                        "MANAGER",
                        "leads.csv",
                        HEADER
                                + "Sans téléphone,,,web,,,\n"
                                + "Source inconnue,+212600000010,,pigeon,,,\n"
                                + "Score hors bornes,+212600000011,,web,,,500\n"
                                + "Valide,+212600000012,,web,,,10\n")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.errorCount").value(3));
        assertThat(dossiers(A)).extracting(d -> d.get("lead_name")).containsExactly("Valide");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM import_job WHERE org_id = ?", String.class, A))
                .isEqualTo("COMPLETED");
    }

    @Test
    void aKnownPhoneIsSkippedOrUpdatedAsAsked() throws Exception {
        importCsv(A, "MANAGER", "a.csv", HEADER + "Nadia,+212600000020,,web,,Première,\n")
                .andExpect(status().isOk());
        importCsv(A, "MANAGER", "b.csv", HEADER + "Nadia A.,+212600000020,,web,,Deuxième,\n")
                .andExpect(jsonPath("$.skippedCount").value(1));
        assertThat(dossiers(A)).hasSize(1);

        importCsv(
                        A,
                        "MANAGER",
                        "c.csv",
                        HEADER + "Nadia Alami,+212600000020,,web,,Troisième,\n",
                        "OVERWRITE")
                .andExpect(jsonPath("$.successCount").value(1));
        assertThat(dossiers(A)).extracting(d -> d.get("lead_name")).containsExactly("Nadia Alami");

        // Le même numéro dans une autre agence n'est pas un doublon.
        importCsv(B, "MANAGER", "d.csv", HEADER + "Nadia,+212600000020,,web,,,\n")
                .andExpect(jsonPath("$.successCount").value(1));
        assertThat(dossiers(A)).hasSize(1);
        assertThat(dossiers(B)).hasSize(1);
    }

    @Test
    void aFrenchExcelCsvWithSemicolonsIsImported() throws Exception {
        // Excel en français enregistre le CSV avec « ; » et en Windows-1252 (vague 3).
        byte[] csv =
                "name;phone;email;source;lead_source;notes;score\nRémi Lahlou;+212600000050;;web;;;\n"
                        .getBytes(java.nio.charset.Charset.forName("windows-1252"));
        mockMvc.perform(
                        multipart("/api/v1/leads/import")
                                .file(new MockMultipartFile("file", "leads.csv", "text/csv", csv))
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "manager-" + A, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1));
        assertThat(dossiers(A)).extracting(d -> d.get("lead_name")).containsExactly("Rémi Lahlou");
    }

    @Test
    void unreadableFilesAreRefusedWithoutAServerError() throws Exception {
        importCsv(A, "MANAGER", "leads.xlsx", HEADER).andExpect(status().isBadRequest());
        importCsv(A, "MANAGER", "vide.csv", "").andExpect(status().isBadRequest());
        importCsv(A, "MANAGER", "leads.csv", "nom;tel\n\"pas fermé,1\n")
                .andExpect(status().isBadRequest());
        importCsv(A, "MANAGER", "leads.csv", HEADER + "X,+212600000030,,web,,,\n", "FUSION")
                .andExpect(status().isBadRequest());
        assertThat(dossiers(A)).isEmpty();
    }

    @Test
    void ownersAndReadOnlyAgenciesImportNothing() throws Exception {
        importCsv(A, "OWNER", "leads.csv", HEADER + "X,+212600000040,,web,,,\n")
                .andExpect(status().isForbidden());
        agencies.readOnly(A);
        importCsv(A, "MANAGER", "leads.csv", HEADER + "X,+212600000041,,web,,,\n")
                .andExpect(status().isPaymentRequired());
        assertThat(dossiers(A)).isEmpty();
    }
}
