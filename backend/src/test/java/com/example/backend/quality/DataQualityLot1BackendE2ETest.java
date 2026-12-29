package com.example.backend.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.ConsentProof;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-31 Qualité des données, lot 1 : import simulé avant écriture et bilan en quatre compteurs,
 * doublons sur le téléphone normalisé et l'e-mail sans majuscules, propriétaire connu rattaché à
 * l'import d'annonces, preuve de consentement dans la langue lue, aucun consentement à l'import,
 * numéros illisibles listés pour l'administrateur. Pas de module ; « mes dossiers » : les
 * recherches passent par les filtres ordinaires du dossier.
 */
@BackendE2ETest
class DataQualityLot1BackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-QDD-A";
    private static final String B = "ORG-QDD-B";
    private static final String LEAD_MAPPING = "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DossierRepository dossiers;
    @Autowired private ConsentementRepository consents;
    @Autowired private com.example.backend.people.ContactRepository contacts;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @PersistenceContext private EntityManager entityManager;

    // ── outils ───────────────────────────────────────────────────────────────────────────────

    private Long openDossier(String org, String name, String phone, String email) {
        Dossier d = new Dossier();
        d.setOrgId(org);
        d.setLeadName(name);
        d.setLeadPhone(phone);
        d.setLeadEmail(email);
        d.setStatus(DossierStatus.NEW);
        Long id = dossiers.save(d).getId();
        entityManager.flush();
        return id;
    }

    private static MockMultipartFile file(String name, byte[] bytes) {
        return new MockMultipartFile("file", name, "application/octet-stream", bytes);
    }

    private ResultActions leads(
            String path, String org, String role, String name, byte[] bytes, Map<String, String> p)
            throws Exception {
        var request = multipart(path).file(file(name, bytes));
        p.forEach(request::param);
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

    /** 10 leads : 3 déjà suivis (dont un en 06…), 1 sans téléphone, 6 nouveaux. */
    private static byte[] tenLeads() {
        StringBuilder csv = new StringBuilder("Nom;Téléphone;E-mail\n");
        csv.append("Amina Déjà;+212600000101;amina@exemple.ma\n");
        csv.append("Badr Déjà;06 00 00 01 02;badr@exemple.ma\n");
        csv.append("Chama Déjà;0600000103;chama@exemple.ma\n");
        csv.append("Sans Téléphone;;sans@exemple.ma\n");
        for (int i = 4; i < 10; i++) {
            csv.append("Nouveau ").append(i).append(";+21260000020").append(i).append(";\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] workbook(Map<String, List<List<String>>> sheets) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Workbook wb = new Workbook(out, "Atlas", "1.0");
        for (var e : sheets.entrySet()) {
            Worksheet ws = wb.newWorksheet(e.getKey());
            for (int r = 0; r < e.getValue().size(); r++) {
                List<String> row = e.getValue().get(r);
                for (int c = 0; c < row.size(); c++) {
                    ws.value(r, c, row.get(c));
                }
            }
        }
        wb.finish();
        return out.toByteArray();
    }

    // ── EX-QDD-001 à 005 : import de leads simulé ────────────────────────────────────────────

    @Test
    void ca001_theSimulationAnnouncesTheFourCounters_andWritesNothing() throws Exception {
        openDossier(A, "Amina Déjà", "+212600000101", null);
        openDossier(A, "Badr Déjà", "+212600000102", null);
        openDossier(A, "Chama Déjà", "06 00 00 01 03", null);
        int dossiersBefore = count("SELECT COUNT(*) FROM dossier WHERE org_id = ?", A);

        leads(
                        "/api/v1/leads/import/simulate",
                        A,
                        "MANAGER",
                        "leads.csv",
                        tenLeads(),
                        Map.of("mapping", LEAD_MAPPING))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simulation").value(true))
                .andExpect(jsonPath("$.totalRows").value(10))
                .andExpect(jsonPath("$.created").value(6))
                .andExpect(jsonPath("$.completed").value(3))
                .andExpect(jsonPath("$.ignored").value(0))
                .andExpect(jsonPath("$.refused").value(1))
                .andExpect(jsonPath("$.lines[3].outcome").value("REFUSED"))
                .andExpect(jsonPath("$.lines[3].reason").value("Téléphone : Le téléphone manque."))
                .andExpect(jsonPath("$.importJobId").doesNotExist());
        assertThat(count("SELECT COUNT(*) FROM dossier WHERE org_id = ?", A))
                .isEqualTo(dossiersBefore);
        assertThat(count("SELECT COUNT(*) FROM import_job WHERE org_id = ?", A)).isZero();
        assertThat(count("SELECT COUNT(*) FROM lead WHERE org_id = ? AND email IS NOT NULL", A))
                .as("rien de complété par la simulation")
                .isZero();
    }

    @Test
    void ca001_ca003_ca032_theImportCompletesKnownPeople_keepsValues_andGivesNoConsent()
            throws Exception {
        Long known = openDossier(A, "Amina Déjà", "+212600000101", "ancienne@exemple.ma");
        openDossier(A, "Badr Déjà", "+212600000102", null);
        openDossier(A, "Chama Déjà", "+212600000103", null);
        byte[] csv =
                ("Nom;Téléphone;E-mail;Consentement\n"
                                + "Amina Déjà;0600000101;;oui\n"
                                + "Badr Déjà;0600000102;badr@exemple.ma;oui\n"
                                + "Nouveau Client;0611223344;nouveau@exemple.ma;oui\n")
                        .getBytes(StandardCharsets.UTF_8);

        leads(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        "clients.csv",
                        csv,
                        Map.of("mapping", LEAD_MAPPING, "duplicates", "COMPLETE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simulation").value(false))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.completed").value(1))
                .andExpect(jsonPath("$.ignored").value(1))
                .andExpect(
                        jsonPath("$.lines[0].reason")
                                .value("Dossier n° " + known + " : déjà à jour."))
                .andExpect(jsonPath("$.importJobId").isNumber());

        // CA-QDD-003 : l'e-mail existant est gardé, une cellule vide n'efface rien.
        assertThat(dossiers.findById(known).orElseThrow().getLeadEmail())
                .isEqualTo("ancienne@exemple.ma");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT l.email FROM lead l JOIN dossier d ON d.lead_id = l.id"
                                        + " WHERE d.org_id = ? AND l.name = 'Badr Déjà'",
                                String.class,
                                A))
                .isEqualTo("badr@exemple.ma");
        // Le nouveau lead : numéro au format international, origine gardée, aucun consentement.
        Map<String, Object> created =
                jdbc.queryForMap(
                        "SELECT l.phone, l.import_job_id, d.id AS dossier_id FROM lead l JOIN"
                                + " dossier d ON d.lead_id = l.id WHERE d.org_id = ? AND l.name ="
                                + " 'Nouveau Client'",
                        A);
        assertThat(created.get("phone")).isEqualTo("+212611223344");
        assertThat(created.get("import_job_id")).isNotNull();
        assertThat(count("SELECT COUNT(*) FROM consentement WHERE org_id = ?", A))
                .as("CA-QDD-032 : un import ne donne jamais de consentement")
                .isZero();
        Map<String, Object> job =
                jdbc.queryForMap(
                        "SELECT kind, filename, created_count, completed_count, skipped_count,"
                                + " error_count, success_count FROM import_job WHERE org_id = ?",
                        A);
        assertThat(job.get("kind")).isEqualTo("LEADS");
        assertThat(((Number) job.get("created_count")).intValue()).isEqualTo(1);
        assertThat(((Number) job.get("completed_count")).intValue()).isEqualTo(1);
        assertThat(((Number) job.get("skipped_count")).intValue()).isEqualTo(1);
        assertThat(((Number) job.get("success_count")).intValue()).isEqualTo(2);

        mockMvc.perform(
                        get("/api/v1/dossiers/" + created.get("dossier_id") + "/import-origin")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filename").value("clients.csv"))
                .andExpect(jsonPath("$.kind").value("LEADS"))
                .andExpect(jsonPath("$.importedAt").isNotEmpty());
        mockMvc.perform(
                        get("/api/v1/dossiers/" + known + "/import-origin")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isNoContent());
        // Une autre agence ne lit pas l'origine.
        mockMvc.perform(
                        get("/api/v1/dossiers/" + created.get("dossier_id") + "/import-origin")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "agent-" + B, "AGENT")))
                .andExpect(status().isNotFound());
    }

    @Test
    void replaceIsForTheAdministrator_andAnEmptyCellNeverErases() throws Exception {
        Long known = openDossier(A, "Ancien Nom", "+212600000301", "garde@exemple.ma");
        byte[] csv =
                "Nom;Téléphone;E-mail\nNouveau Nom;0600000301;\n".getBytes(StandardCharsets.UTF_8);
        Map<String, String> replace = Map.of("mapping", LEAD_MAPPING, "duplicates", "REPLACE");

        leads("/api/v1/leads/import/simulate", A, "MANAGER", "f.csv", csv, replace)
                .andExpect(status().isForbidden());
        leads("/api/v1/leads/import", A, "MANAGER", "f.csv", csv, replace)
                .andExpect(status().isForbidden());
        assertThat(dossiers.findById(known).orElseThrow().getLeadName()).isEqualTo("Ancien Nom");

        leads("/api/v1/leads/import", A, "ADMIN", "f.csv", csv, replace)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(1));
        entityManager.clear();
        Dossier d = dossiers.findById(known).orElseThrow();
        assertThat(d.getLeadName()).isEqualTo("Nouveau Nom");
        assertThat(d.getLeadEmail()).isEqualTo("garde@exemple.ma");
    }

    @Test
    void ca005_aDossierCreatedBetweenSimulationAndImportIsReported() throws Exception {
        byte[] csv = "Nom;Téléphone\nSara Alami;0661000501\n".getBytes(StandardCharsets.UTF_8);
        leads(
                        "/api/v1/leads/import/simulate",
                        A,
                        "MANAGER",
                        "s.csv",
                        csv,
                        Map.of("mapping", "{\"NAME\":0,\"PHONE\":1}"))
                .andExpect(jsonPath("$.lines[0].outcome").value("CREATED"));
        openDossier(A, "Sara Alami", "+212661000501", null);

        leads(
                        "/api/v1/leads/import",
                        A,
                        "MANAGER",
                        "s.csv",
                        csv,
                        Map.of(
                                "mapping",
                                "{\"NAME\":0,\"PHONE\":1}",
                                "expected",
                                "{\"2\":\"CREATED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.changed.length()").value(1))
                .andExpect(jsonPath("$.changed[0].row").value(2))
                .andExpect(jsonPath("$.changed[0].expected").value("CREATED"))
                .andExpect(jsonPath("$.changed[0].actual").value("IGNORED"));
    }

    @Test
    void ca002_ca004_frenchHeadersAreProposed_andTheAgentChoosesTheSheet() throws Exception {
        Map<String, List<List<String>>> sheets = new java.util.LinkedHashMap<>();
        sheets.put("Vide", List.of());
        sheets.put(
                "Clients",
                List.of(
                        List.of("Nom", "Téléphone", "E-mail"),
                        List.of("Leila", "0661000601", "l@exemple.ma")));
        byte[] xlsx = workbook(sheets);
        leads("/api/v1/leads/import/preview", A, "MANAGER", "clients.xlsx", xlsx, Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sheet").value("Clients"))
                .andExpect(jsonPath("$.sheets.length()").value(2))
                .andExpect(jsonPath("$.columns[0].suggestedField").value("NAME"))
                .andExpect(jsonPath("$.columns[1].suggestedField").value("PHONE"))
                .andExpect(jsonPath("$.columns[2].suggestedField").value("EMAIL"));
        leads(
                        "/api/v1/leads/import/preview",
                        A,
                        "MANAGER",
                        "clients.xlsx",
                        xlsx,
                        Map.of("sheet", "Vide"))
                .andExpect(status().isBadRequest());
        leads(
                        "/api/v1/leads/import/preview",
                        A,
                        "MANAGER",
                        "clients.xlsx",
                        "pas un classeur".getBytes(),
                        Map.of())
                .andExpect(status().isBadRequest());
    }

    @Test
    void leadImportIsForAgencyMembersOnly() throws Exception {
        leads(
                        "/api/v1/leads/import/simulate",
                        A,
                        "OWNER",
                        "l.csv",
                        tenLeads(),
                        Map.of("mapping", LEAD_MAPPING))
                .andExpect(status().isForbidden());
        leads(
                        "/api/v1/leads/import/simulate",
                        A,
                        "ACCOUNTANT",
                        "l.csv",
                        tenLeads(),
                        Map.of("mapping", LEAD_MAPPING))
                .andExpect(status().isForbidden());
        leads(
                        "/api/v1/leads/import/simulate",
                        A,
                        "MANAGER",
                        "l.csv",
                        tenLeads(),
                        Map.of("mapping", "{\"NAME\":0}"))
                .andExpect(status().isBadRequest());
    }

    // ── EX-QDD-010 à 014 : doublons ─────────────────────────────────────────────────────────

    @Test
    void ca010_ca011_ca014_duplicatesComparePhoneInAnySpellingAndEmailWithoutCase()
            throws Exception {
        Long a = openDossier(A, "Yassine", "+212600000000", "Sara@Mail.ma");
        openDossier(B, "Autre agence", "+212600000000", "sara@mail.ma");

        mockMvc.perform(
                        get("/api/v1/dossiers/check-duplicates")
                                .param("phone", "06 00 00 00 00")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(a));
        mockMvc.perform(
                        get("/api/v1/dossiers/check-duplicates")
                                .param("phone", "0611111111")
                                .param("email", " sara@mail.ma ")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(a));
        mockMvc.perform(
                        get("/api/v1/dossiers/check-duplicates")
                                .param("phone", "+212600000000")
                                .param("excludeId", String.valueOf(a))
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isNoContent());
        // Ancien appel, téléphone seul.
        mockMvc.perform(
                        get("/api/v1/dossiers/check-duplicates")
                                .param("leadPhone", "00212600000000")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(jsonPath("$[0].id").value(a));
        mockMvc.perform(
                        get("/api/v1/dossiers/check-duplicates")
                                .param("phone", "0600000000")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "owner-" + A, "OWNER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void ex010_aPhoneTypedLocallyIsStoredInternationally_andAnUnreadableOneIsKept()
            throws Exception {
        mockMvc.perform(
                        post("/api/v1/dossiers")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"leadName\":\"Omar\",\"leadPhone\":\"06 12-34.56"
                                                + " 78\",\"leadEmail\":\"omar@exemple.ma\"}")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isCreated());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT phone FROM lead WHERE org_id = ? AND name = 'Omar'",
                                String.class,
                                A))
                .isEqualTo("+212612345678");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT email FROM lead WHERE org_id = ? AND name = 'Omar'",
                                String.class,
                                A))
                .isEqualTo("omar@exemple.ma");

        openDossier(A, "Illisible", "abc", null);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT phone FROM lead WHERE org_id = ? AND name = 'Illisible'",
                                String.class,
                                A))
                .isEqualTo("abc");
        // CA-QDD-013 : l'administrateur voit le numéro illisible ; un agent n'a pas cette liste.
        mockMvc.perform(
                        get("/api/v1/contacts/unreadable-phones")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "admin-" + A, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].phone").value("abc"))
                .andExpect(jsonPath("$.items[0].dossierId").isNumber());
        mockMvc.perform(
                        get("/api/v1/contacts/unreadable-phones")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "admin-" + B, "ADMIN")))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(
                        get("/api/v1/contacts/unreadable-phones")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void ca012_threeListingsOfTheSameOwner_andAKnownOwner_makeNoExtraContact() throws Exception {
        com.example.backend.people.ContactEntity rachid =
                new com.example.backend.people.ContactEntity();
        rachid.setOrgId(A);
        rachid.setDisplayName("Rachid Connu");
        rachid.setPhone("+212661000701");
        Long known = contacts.save(rachid).getId();
        entityManager.flush();
        String csv =
                "Titre;Transaction;Ville;Propriétaire;Tél. propriétaire;E-mail\n"
                        + "Studio 1;Vente;Rabat;Hind Owner;0661000700;hind@exemple.ma\n"
                        + "Studio 2;Vente;Rabat;Hind Owner;+212661000700;\n"
                        + "Studio 3;Vente;Rabat;;;hind@exemple.ma\n"
                        + "Villa Connue;Vente;Rabat;Rachid Connu;06 61 00 07 01;rachid@exemple.ma\n";
        String mapping =
                "{\"TITLE\":0,\"TYPE\":1,\"CITY\":2,\"OWNER_NAME\":3,\"OWNER_PHONE\":4,"
                        + "\"OWNER_EMAIL\":5}";
        var request =
                multipart("/api/v1/annonces/import/simulate")
                        .file(file("a.csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .param("mapping", mapping);
        // Rachid est connu : la simulation le propose (ligne 5) sans le compter, l'agent coche.
        mockMvc.perform(request.header(TENANT_HEADER, A).with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(4))
                .andExpect(jsonPath("$.ownersCreated").value(1))
                .andExpect(jsonPath("$.ownersLinked").value(1))
                .andExpect(jsonPath("$.ownerProposals.length()").value(1))
                .andExpect(jsonPath("$.ownerProposals[0].row").value(5))
                .andExpect(jsonPath("$.ownerProposals[0].contactId").value(known))
                .andExpect(jsonPath("$.ownerProposals[0].name").value("Rachid Connu"));
        assertThat(count("SELECT COUNT(*) FROM annonce WHERE org_id = ?", A)).isZero();

        mockMvc.perform(
                        multipart("/api/v1/annonces/import")
                                .file(file("a.csv", csv.getBytes(StandardCharsets.UTF_8)))
                                .param("mapping", mapping)
                                .param("linkOwners", "{\"5\":" + known + "}")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(4))
                .andExpect(jsonPath("$.ownersCreated").value(1))
                .andExpect(jsonPath("$.ownersLinked").value(2));
        // Hind : une fiche pour ses deux lignes avec téléphone ; la ligne sans téléphone n'a pas
        // de propriétaire (comme avant). Rachid : sa fiche connue, complétée de l'e-mail.
        assertThat(count("SELECT COUNT(*) FROM contact WHERE org_id = ?", A)).isEqualTo(2);
        assertThat(
                        count(
                                "SELECT COUNT(DISTINCT contact_id) FROM dossier WHERE org_id = ?"
                                        + " AND case_type = 'CRM_MANDATE_SALE'",
                                A))
                .isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT email FROM contact WHERE id = ?", String.class, known))
                .isEqualTo("rachid@exemple.ma");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT import_job_id FROM contact WHERE id = ?",
                                Long.class,
                                known))
                .as("une fiche connue garde son origine")
                .isNull();
    }

    @Test
    void ca012_aKnownOwnerIsNeverLinkedWithoutTheAgentsTick() throws Exception {
        com.example.backend.people.ContactEntity rachid =
                new com.example.backend.people.ContactEntity();
        rachid.setOrgId(A);
        rachid.setDisplayName("Rachid Connu");
        rachid.setPhone("+212661000801");
        Long known = contacts.save(rachid).getId();
        com.example.backend.people.ContactEntity other =
                new com.example.backend.people.ContactEntity();
        other.setOrgId(A);
        other.setDisplayName("Autre Personne");
        other.setPhone("+212661000899");
        Long elsewhere = contacts.save(other).getId();
        entityManager.flush();
        String csv =
                "Titre;Transaction;Ville;Propriétaire;Tél. propriétaire\n"
                        + "Villa A;Vente;Rabat;Rachid Connu;0661000801\n"
                        + "Villa B;Vente;Rabat;Rachid Connu;0661000801\n";
        String mapping = "{\"TITLE\":0,\"TYPE\":1,\"CITY\":2,\"OWNER_NAME\":3,\"OWNER_PHONE\":4}";

        // Rien de coché, ou une fiche qui n'est pas celle proposée : un nouveau propriétaire,
        // repris par la ligne suivante du même fichier.
        mockMvc.perform(
                        multipart("/api/v1/annonces/import")
                                .file(file("a.csv", csv.getBytes(StandardCharsets.UTF_8)))
                                .param("mapping", mapping)
                                .param("linkOwners", "{\"2\":" + elsewhere + "}")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.ownersCreated").value(1))
                .andExpect(jsonPath("$.ownersLinked").value(1));
        assertThat(count("SELECT COUNT(*) FROM contact WHERE org_id = ?", A)).isEqualTo(3);
        assertThat(
                        count(
                                "SELECT COUNT(*) FROM dossier WHERE org_id = ? AND contact_id IN"
                                        + " (?, ?)",
                                A,
                                known,
                                elsewhere))
                .isZero();
    }

    // ── EX-QDD-030 et 031 : preuve de consentement ──────────────────────────────────────────

    @Test
    void ca030_aVisitorReadingArabicHasTheArabicTextAsProof() throws Exception {
        Annonce annonce =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(A)
                        .withType(AnnonceType.SALE)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .withCity("Fès")
                        .persist();
        PortalLeadRequest r = new PortalLeadRequest();
        r.setAnnonceId(annonce.getId());
        r.setRequestType("INFO");
        r.setName("Zineb");
        r.setPhone("0661000801");
        r.setConsent(true);
        r.setLanguage("ar");
        mockMvc.perform(
                        post("/api/v1/portal/leads")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(r)))
                .andExpect(status().isCreated());
        entityManager.flush();
        List<ConsentementEntity> saved =
                consents.findAll().stream().filter(c -> A.equals(c.getOrgId())).toList();
        assertThat(saved).isNotEmpty();
        assertThat(saved)
                .allSatisfy(
                        c -> {
                            assertThat(c.getMeta().get(ConsentProof.TEXT))
                                    .isEqualTo(ConsentProof.PUBLIC_CONTACT_AR);
                            assertThat(c.getMeta().get(ConsentProof.LANGUAGE)).isEqualTo("ar");
                            assertThat(c.getMeta().get(ConsentProof.VERSION))
                                    .isEqualTo("PUBLIC_CONTACT_V1");
                        });
    }

    @Test
    void ca031_theConfirmationLinkRecordsTheTextAndVersionItShowed() throws Exception {
        Long dossierId = openDossier(A, "Karim Lien", "+212600000901", null);
        String json =
                mockMvc.perform(
                                post("/api/v1/dossiers/" + dossierId + "/consent-links")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"channel\":\"WHATSAPP\",\"consentType\":\"MARKETING\"}")
                                        .header(TENANT_HEADER, A)
                                        .with(asUser(A, "agent-" + A, "AGENT")))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode node = objectMapper.readTree(json);
        String url = node.get("url").asText();
        String token = url.substring(url.lastIndexOf('/') + 1);
        String shown =
                objectMapper
                        .readTree(
                                mockMvc.perform(get("/api/v1/public/consent/" + token))
                                        .andExpect(status().isOk())
                                        .andExpect(
                                                jsonPath("$.consentTextVersion")
                                                        .value("CLIENT_LINK_V1"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8))
                        .get("consentText")
                        .asText();
        assertThat(shown).startsWith("Votre conseiller immobilier souhaite").contains("WhatsApp");

        mockMvc.perform(
                        post("/api/v1/public/consent/" + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"decision\":\"ACCEPT\"}"))
                .andExpect(status().isOk());
        entityManager.flush();
        ConsentementEntity c =
                consents.findAll().stream()
                        .filter(
                                x ->
                                        x.getDossier() != null
                                                && dossierId.equals(x.getDossier().getId()))
                        .findFirst()
                        .orElseThrow();
        assertThat(c.getMeta().get(ConsentProof.TEXT)).isEqualTo(shown);
        assertThat(c.getMeta().get(ConsentProof.VERSION)).isEqualTo("CLIENT_LINK_V1");
        assertThat(c.getMeta().get(ConsentProof.LANGUAGE)).isEqualTo("fr");
        assertThat(c.getMeta().get("ipAddress")).isNotNull();
    }

    @Test
    void anAgentNoteCarriesTheServerText_andAProofCannotBeRewritten() throws Exception {
        Long dossierId = openDossier(A, "Note Agent", "+212600001001", null);
        String json =
                mockMvc.perform(
                                post("/api/v1/consentements")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"dossierId\":"
                                                        + dossierId
                                                        + ",\"channel\":\"WHATSAPP\",\"consentType\":"
                                                        + "\"TRANSACTIONNEL\",\"status\":\"GRANTED\","
                                                        + "\"meta\":{\"source\":\"AGENT\",\"method\":"
                                                        + "\"PHONE_CALL\",\"consentText\":\"faux\"}}")
                                        .header(TENANT_HEADER, A)
                                        .with(asUser(A, "agent-" + A, "AGENT")))
                        .andExpect(status().isCreated())
                        .andExpect(
                                jsonPath("$.meta.consentText")
                                        .value(
                                                "Déclaration de l'agent : le client a donné son"
                                                        + " accord au téléphone pour être contacté au"
                                                        + " sujet de son dossier par WhatsApp."))
                        .andExpect(jsonPath("$.meta.consentTextVersion").value("AGENT_NOTE_V1"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        long id = objectMapper.readTree(json).get("id").asLong();
        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                        "/api/v1/consentements/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"channel\":\"WHATSAPP\",\"status\":\"REVOKED\",\"meta\":"
                                                + "{\"consentText\":\"réécrit\",\"note\":\"retrait\"}}")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "agent-" + A, "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.note").value("retrait"))
                .andExpect(jsonPath("$.meta.consentTextVersion").value("AGENT_NOTE_V1"))
                .andExpect(
                        jsonPath("$.meta.consentText")
                                .value(org.hamcrest.Matchers.startsWith("Déclaration de l'agent")));
    }

    /** R-QDD-09 : seul le client apporte la preuve de son accord, jamais un membre. */
    @Test
    void aMemberCannotSupplyTheClientsProof_norStretchIt() throws Exception {
        Long dossierId = openDossier(A, "Preuve Client", "+212600001002", null);
        for (String source : new String[] {"CLIENT_LINK", "PORTAIL", "CLIENT_SPACE", ""}) {
            String meta =
                    (source.isEmpty() ? "" : "\"source\":\"" + source + "\",")
                            + "\"doubleOptInConfirmed\":true,\"optInTimestamp\":"
                            + "\"2026-01-01T10:00:00\",\"ipAddress\":\"203.0.113.9\"";
            consent(
                            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                    .post("/api/v1/consentements"),
                            "{\"dossierId\":"
                                    + dossierId
                                    + ",\"channel\":\"WHATSAPP\",\"consentType\":\"MARKETING\","
                                    + "\"status\":\"GRANTED\",\"meta\":{"
                                    + meta
                                    + "}}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.meta.source").value("AGENT"))
                    .andExpect(jsonPath("$.meta.doubleOptInConfirmed").doesNotExist())
                    .andExpect(jsonPath("$.meta.optInTimestamp").doesNotExist())
                    .andExpect(jsonPath("$.meta.ipAddress").doesNotExist())
                    .andExpect(jsonPath("$.meta.changedBy").value("agent-" + A));
        }

        // Accord vraiment donné par le client : l'agent ne l'étend pas à un autre canal.
        com.example.backend.entity.ConsentementEntity given =
                testDataBuilder
                        .consentementBuilder()
                        .withDossier(
                                testDataBuilder
                                        .dossierBuilder()
                                        .withOrgId(A)
                                        .withLeadName("Preuve Vraie")
                                        .withLeadPhone("+212600001003")
                                        .persist())
                        .withChannel(com.example.backend.entity.enums.ConsentementChannel.EMAIL)
                        .withStatus(com.example.backend.entity.enums.ConsentementStatus.GRANTED)
                        .withMeta(
                                new java.util.HashMap<>(
                                        java.util.Map.of(
                                                "source", "CLIENT_LINK",
                                                "doubleOptInConfirmed", true)))
                        .persist();
        consent(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(
                                "/api/v1/consentements/" + given.getId()),
                        "{\"channel\":\"WHATSAPP\",\"status\":\"GRANTED\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meta.source").value("AGENT"))
                .andExpect(jsonPath("$.meta.doubleOptInConfirmed").doesNotExist());
    }

    private org.springframework.test.web.servlet.ResultActions consent(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
            String body)
            throws Exception {
        return mockMvc.perform(
                request.contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "agent-" + A, "AGENT")));
    }
}
