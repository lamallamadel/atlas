package com.example.backend.listingimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.people.SocieteEntity;
import com.example.backend.people.SocieteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-03 Import guidé (EX-CRM-039 à 046) : contacts avec leur société, imports de sociétés et de
 * dossiers, choix de l'agent pour chaque doublon, cellules corrigées dans l'aperçu, accord déclaré
 * pour tout le fichier, annulation en un clic pendant 14 jours, responsable seulement. Pas de
 * module ; « mes dossiers » sans objet (l'import n'est ouvert qu'au responsable).
 */
@BackendE2ETest
class GuidedImportBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-GUIDE-A";
    private static final String B = "ORG-GUIDE-B";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SocieteRepository companies;
    @PersistenceContext private EntityManager entityManager;

    private ResultActions send(
            String url, String org, String role, String csv, Map<String, String> params)
            throws Exception {
        var request =
                multipart(url)
                        .file(
                                new MockMultipartFile(
                                        "file",
                                        "fichier.csv",
                                        "text/csv",
                                        csv.getBytes(StandardCharsets.UTF_8)));
        params.forEach(request::param);
        ResultActions result =
                mockMvc.perform(
                        request.header(TENANT_HEADER, org)
                                .with(asUser(org, role.toLowerCase() + "-" + org, role)));
        entityManager.flush();
        return result;
    }

    private int count(String sql, Object... args) {
        entityManager.flush();
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private long importId(ResultActions result) throws Exception {
        JsonNode body =
                objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
        return body.get("importJobId").asLong();
    }

    // ── EX-CRM-046 : responsable seulement ──────────────────────────────────────────────────

    @Test
    void ca12_anAgentCannotImportNorCancel() throws Exception {
        String csv = "Nom;Téléphone\nNadia;0661000001\n";
        Map<String, String> m = Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}");
        send("/api/v1/contacts/import/simulate", A, "AGENT", csv, m)
                .andExpect(status().isForbidden());
        send("/api/v1/contacts/import", A, "AGENT", csv, m).andExpect(status().isForbidden());
        send("/api/v1/leads/import", A, "AGENT", csv, m).andExpect(status().isForbidden());
        send(
                        "/api/v1/companies/import",
                        A,
                        "AGENT",
                        "Nom\nAcme\n",
                        Map.of("mapping", "{\"NAME\":0}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/api/v1/imports")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isForbidden());
        assertThat(count("SELECT COUNT(*) FROM contact WHERE org_id = ?", A)).isZero();
        // Le responsable, lui, importe.
        send("/api/v1/contacts/import", A, "MANAGER", csv, m)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1));
    }

    // ── EX-CRM-039 : contacts avec leur société ─────────────────────────────────────────────

    @Test
    void ca039_contactsWithTheirCompany_oneCompanyForTheWholeFile() throws Exception {
        SocieteEntity known = new SocieteEntity();
        known.setOrgId(A);
        known.setName("Atlas Bâtiment");
        known.setIce("001234567000089");
        companies.save(known);
        entityManager.flush();
        String csv =
                "Nom;Téléphone;Société;ICE\n"
                        + "Nadia Bennis;0661000001;Riad Conseil;\n"
                        + "Karim Bennis;0661000002;riad conseil;\n"
                        + "Salma Idrissi;0661000003;Autre nom;001234567000089\n"
                        + "Sans Société;0661000004;;\n";
        Map<String, String> m =
                Map.of("mapping", "{\"NAME\":0,\"PHONE\":1,\"COMPANY\":2,\"COMPANY_ICE\":3}");
        send("/api/v1/contacts/import/simulate", A, "MANAGER", csv, m)
                .andExpect(jsonPath("$.created").value(4))
                .andExpect(
                        jsonPath("$.lines[0].reason")
                                .value("Nouveau contact. Nouvelle société « Riad Conseil »."))
                .andExpect(
                        jsonPath("$.lines[2].reason")
                                .value("Nouveau contact. Société « Atlas Bâtiment » déjà connue."));
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isEqualTo(1);

        send("/api/v1/contacts/import", A, "MANAGER", csv, m)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(4));
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isEqualTo(2);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM contact c JOIN societe s ON s.id ="
                                        + " c.societe_id WHERE c.org_id = ? AND s.name = 'Riad"
                                        + " Conseil'",
                                A))
                .isEqualTo(2);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM contact WHERE org_id = ? AND societe_id = ?",
                                A,
                                known.getId()))
                .isEqualTo(1);
    }

    @Test
    void ca039_aLeadKeepsItsCompany_andItsContactGetsItAtQualification() throws Exception {
        send(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        "Nom;Téléphone;Société\nNadia Bennis;0661000091;Riad Conseil\n",
                        Map.of("mapping", "{\"NAME\":0,\"PHONE\":1,\"COMPANY\":2}"))
                .andExpect(jsonPath("$.created").value(1));
        Long dossier =
                jdbc.queryForObject("SELECT id FROM dossier WHERE org_id = ?", Long.class, A);
        Long company =
                jdbc.queryForObject("SELECT id FROM societe WHERE org_id = ?", Long.class, A);
        entityManager.clear();
        for (String code : new String[] {"CRM_QUALIFYING", "CRM_QUALIFIED"}) {
            mockMvc.perform(
                            patch("/api/v1/dossiers/" + dossier + "/status")
                                    .contentType(
                                            org.springframework.http.MediaType.APPLICATION_JSON)
                                    .content("{\"statusCode\":\"" + code + "\"}")
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, "admin-" + A, "ADMIN")))
                    .andExpect(status().isOk());
        }
        assertThat(
                        jdbc.queryForObject(
                                "SELECT c.societe_id FROM lead l JOIN contact c ON c.id ="
                                        + " l.contact_id JOIN dossier d ON d.lead_id = l.id WHERE"
                                        + " d.id = ?",
                                Long.class,
                                dossier))
                .isEqualTo(company);
    }

    // ── EX-CRM-040 : boutons Sociétés et Dossiers ───────────────────────────────────────────

    @Test
    void ca040_companiesImport_knownIceIsCompleted_notDuplicated() throws Exception {
        SocieteEntity known = new SocieteEntity();
        known.setOrgId(A);
        known.setName("Atlas Bâtiment");
        known.setIce("001234567000089");
        companies.save(known);
        entityManager.flush();
        String csv =
                "Raison sociale;ICE;RC\n"
                        + "Atlas Batiment SARL;001234567000089;RC 123\n"
                        + "Riad Conseil;;\n"
                        + "Riad Conseil;;\n"
                        + ";001234567000090;\n"
                        + "Mauvais ICE;12;\n";
        Map<String, String> m = Map.of("mapping", "{\"NAME\":0,\"ICE\":1,\"RC_NUMBER\":2}");
        send("/api/v1/companies/import/preview", A, "MANAGER", csv, Map.of())
                .andExpect(jsonPath("$.columns[0].suggestedField").value("NAME"))
                .andExpect(jsonPath("$.columns[1].suggestedField").value("ICE"));
        send("/api/v1/companies/import/simulate", A, "MANAGER", csv, m)
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.completed").value(1));
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isEqualTo(1);
        send("/api/v1/companies/import", A, "MANAGER", csv, m)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.completed").value(1))
                .andExpect(jsonPath("$.ignored").value(1))
                .andExpect(jsonPath("$.refused").value(2))
                .andExpect(jsonPath("$.lines[0].match").value("Société « Atlas Bâtiment »"));
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT rc_number FROM societe WHERE id = ?",
                                String.class,
                                known.getId()))
                .isEqualTo("RC 123");
        send("/api/v1/companies/import", B, "MANAGER", csv, m)
                .andExpect(jsonPath("$.created").value(2));
    }

    @Test
    void ca040_dossiersImport_createsDossiersOfTheChosenType() throws Exception {
        String csv = "Nom;Téléphone\nNadia Bennis;0661000011\nKarim Alami;0661000012\n";
        Map<String, String> m =
                Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}", "caseType", "CRM_LEAD_RENT");
        send("/api/v1/leads/import", A, "MANAGER", csv, m)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kind").value("DOSSIERS"))
                .andExpect(jsonPath("$.created").value(2));
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND case_type ="
                                        + " 'CRM_LEAD_RENT'",
                                A))
                .isEqualTo(2);
        send(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        csv,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1}",
                                "caseType",
                                "CRM_LEAD_B2B_DEMO"))
                .andExpect(status().isBadRequest());
    }

    // ── EX-CRM-041 : l'agent décide pour chaque doublon ─────────────────────────────────────

    @Test
    void ca041_eachDuplicateIsShown_andDecidedRowByRow() throws Exception {
        String first = "Nom;Téléphone;E-mail\nNadia Bennis;0661000021;\nKarim Alami;0661000022;\n";
        Map<String, String> m = Map.of("mapping", "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}");
        send("/api/v1/contacts/import", A, "MANAGER", first, m).andExpect(status().isOk());

        String second =
                "Nom;Téléphone;E-mail\n"
                        + "Nadia Bennis;+212661000021;nadia@exemple.ma\n"
                        + "Salma Alami;0661000022;salma@exemple.ma\n";
        // Simulation : les deux lignes nomment la fiche connue ; l'autre nom devient une autre
        // personne tant que l'agent ne dit rien.
        send("/api/v1/contacts/import/simulate", A, "MANAGER", second, m)
                .andExpect(jsonPath("$.lines[0].match").value("Contact « Nadia Bennis »"))
                .andExpect(jsonPath("$.lines[0].outcome").value("COMPLETED"))
                .andExpect(
                        jsonPath("$.lines[1].match").value("Contact « Karim Alami » (autre nom)"))
                .andExpect(jsonPath("$.lines[1].outcome").value("CREATED"));

        // L'agent ignore Nadia et dit que Salma est la même personne que Karim : on complète.
        send(
                        "/api/v1/contacts/import",
                        A,
                        "MANAGER",
                        second,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}",
                                "rowModes",
                                "{\"2\":\"IGNORE\",\"3\":\"COMPLETE\"}"))
                .andExpect(jsonPath("$.ignored").value(1))
                .andExpect(jsonPath("$.completed").value(1))
                .andExpect(jsonPath("$.lines[0].outcome").value("IGNORED"))
                .andExpect(jsonPath("$.created").value(0));
        assertThat(count("SELECT COUNT(*) FROM contact WHERE org_id = ?", A)).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT email FROM contact WHERE org_id = ? AND display_name ="
                                        + " 'Karim Alami'",
                                String.class,
                                A))
                .isEqualTo("salma@exemple.ma");

        // « Remplacer » pour une ligne reste réservé à l'administrateur.
        send(
                        "/api/v1/contacts/import",
                        A,
                        "MANAGER",
                        second,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}",
                                "rowModes",
                                "{\"2\":\"REPLACE\"}"))
                .andExpect(status().isForbidden());
        // « Autre personne » crée une fiche de plus.
        send(
                        "/api/v1/contacts/import",
                        A,
                        "MANAGER",
                        second,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}",
                                "rowModes",
                                "{\"2\":\"CREATE\",\"3\":\"IGNORE\"}"))
                .andExpect(jsonPath("$.created").value(1));
        assertThat(count("SELECT COUNT(*) FROM contact WHERE org_id = ?", A)).isEqualTo(3);
    }

    // ── EX-CRM-042 : accord « à recueillir », ou déclaré pour tout le fichier ───────────────

    @Test
    void ca042_consentIsToCollectByDefault_orDeclaredForTheWholeFile() throws Exception {
        String csv = "Nom;Téléphone\nNadia Bennis;0661000031\nKarim Alami;0661000032\n";
        Map<String, String> m = Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}");
        send("/api/v1/contacts/import", A, "MANAGER", csv, m).andExpect(status().isOk());
        assertThat(count("SELECT COUNT(*) FROM consentement WHERE org_id = ?", A)).isZero();

        // Sans canal, la déclaration est refusée et rien n'est écrit.
        send(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        "Nom;Téléphone\nSalma Idrissi;0661000033\n",
                        Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}", "consentOrigin", "Salon"))
                .andExpect(status().isBadRequest());

        send(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        "Nom;Téléphone\nSalma Idrissi;0661000033\nNadia Bennis;0661000031\n",
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1}",
                                "consentOrigin",
                                "Formulaire du salon de l'immobilier 2026",
                                "consentChannels",
                                "WHATSAPP,EMAIL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(2));
        // Deux canaux, sur le lead de Salma seulement : Nadia est déjà connue et garde ses choix.
        assertThat(count("SELECT COUNT(*) FROM consentement WHERE org_id = ?", A)).isEqualTo(2);
        String proof =
                jdbc.queryForObject(
                        "SELECT CAST(meta_json AS VARCHAR) FROM consentement WHERE org_id = ? AND"
                                + " channel = 'WHATSAPP'",
                        String.class,
                        A);
        assertThat(proof)
                .contains("IMPORT_DECLARATION")
                .contains("Formulaire du salon de l'immobilier 2026")
                .contains("Déclaration de l'agence à l'import du fichier");
    }

    // ── EX-CRM-044 : corriger dans l'aperçu ─────────────────────────────────────────────────

    @Test
    void ca044_aRefusedLineKeepsItsCells_andIsFixedInThePreview() throws Exception {
        String csv = "Nom;Téléphone;E-mail\nNadia Bennis;0661000041;pas-un-mail\n";
        Map<String, String> m = Map.of("mapping", "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}");
        send("/api/v1/contacts/import/simulate", A, "MANAGER", csv, m)
                .andExpect(jsonPath("$.refused").value(1))
                .andExpect(jsonPath("$.lines[0].cells[2]").value("pas-un-mail"));
        send(
                        "/api/v1/contacts/import",
                        A,
                        "MANAGER",
                        csv,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}",
                                "corrections",
                                "{\"2\":{\"2\":\"nadia@exemple.ma\"}}"))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.refused").value(0));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT email FROM contact WHERE org_id = ?", String.class, A))
                .isEqualTo("nadia@exemple.ma");
    }

    // ── EX-CRM-045 : annulation en un clic pendant 14 jours ─────────────────────────────────

    @Test
    void ca11_cancellingAnImportArchivesWhatItCreated() throws Exception {
        String csv =
                "Nom;Téléphone;Société\nNadia Bennis;0661000051;Riad Conseil\nKarim Alami;0661000052;\n";
        long job =
                importId(
                        send(
                                        "/api/v1/leads/import",
                                        A,
                                        "MANAGER",
                                        csv,
                                        Map.of("mapping", "{\"NAME\":0,\"PHONE\":1,\"COMPANY\":2}"))
                                .andExpect(jsonPath("$.created").value(2)));
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND archived_at IS NULL",
                                A))
                .isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isEqualTo(1);

        mockMvc.perform(
                        get("/api/v1/imports")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "manager-" + A, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(job))
                .andExpect(jsonPath("$[0].kind").value("LEADS"))
                .andExpect(jsonPath("$[0].created").value(2));

        // Une autre agence ne voit pas l'import.
        mockMvc.perform(
                        post("/api/v1/imports/" + job + "/cancel")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "manager-" + B, "MANAGER")))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        post("/api/v1/imports/" + job + "/cancel")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "manager-" + A, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiers").value(2))
                .andExpect(jsonPath("$.contacts").value(0))
                .andExpect(jsonPath("$.companies").value(1));
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND archived_at IS NULL",
                                A))
                .isZero();
        assertThat(count("SELECT COUNT(*) FROM societe WHERE org_id = ?", A)).isZero();

        // Rejouée : refusée, rien ne change.
        mockMvc.perform(
                        post("/api/v1/imports/" + job + "/cancel")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "manager-" + A, "MANAGER")))
                .andExpect(status().isConflict());
    }

    @Test
    void ca11_anImportOlderThan14DaysCannotBeCancelled() throws Exception {
        long job =
                importId(
                        send(
                                "/api/v1/contacts/import",
                                A,
                                "ADMIN",
                                "Nom;Téléphone\nNadia Bennis;0661000061\n",
                                Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}")));
        jdbc.update(
                "UPDATE import_job SET created_at = ?, updated_at = ? WHERE id = ?",
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusDays(15)),
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusDays(15)),
                job);
        entityManager.clear();
        mockMvc.perform(
                        post("/api/v1/imports/" + job + "/cancel")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin-" + A, "ADMIN")))
                .andExpect(status().isConflict());
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM contact WHERE org_id = ? AND archived_at IS NULL",
                                A))
                .isEqualTo(1);
    }

    @Test
    void ca11_aContactChangedSinceTheImportIsKept() throws Exception {
        long job =
                importId(
                        send(
                                "/api/v1/contacts/import",
                                A,
                                "MANAGER",
                                "Nom;Téléphone\nNadia Bennis;0661000071\nKarim Alami;0661000072\n",
                                Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}")));
        jdbc.update(
                "UPDATE import_job SET updated_at = ? WHERE id = ?",
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusMinutes(10)),
                job);
        jdbc.update(
                "UPDATE contact SET updated_at = ? WHERE org_id = ? AND display_name = 'Nadia"
                        + " Bennis'",
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now()),
                A);
        jdbc.update(
                "UPDATE contact SET updated_at = ? WHERE org_id = ? AND display_name = 'Karim"
                        + " Alami'",
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusMinutes(10)),
                A);
        entityManager.clear();
        mockMvc.perform(
                        post("/api/v1/imports/" + job + "/cancel")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "manager-" + A, "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contacts").value(1))
                .andExpect(
                        jsonPath("$.kept[0]")
                                .value("Contact « Nadia Bennis » : modifié depuis l'import."));
    }
}
