package com.example.backend.listingimport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Vague 3 du plan « 5 CRM », action 11 : import d'annonces et de propriétaires depuis Excel ou CSV
 * ({@code /api/v1/annonces/import}). Membres de l'agence. Les annonces naissent en brouillon ; un
 * propriétaire avec téléphone devient un dossier de mandat lié à son annonce, attribué à qui
 * importe. Rien n'est envoyé au propriétaire. Pas de module (comme l'import de leads) ; pas d'objet
 * d'une autre agence en entrée (le fichier ne cite aucun id) ; « mes dossiers » sans objet
 * (création seulement).
 */
@BackendE2ETest
class ListingImportBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-LIMPORT-A";
    private static final String B = "ORG-LIMPORT-B";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private static final List<String> HEADERS =
            List.of(
                    "Titre",
                    "Type de bien",
                    "Transaction",
                    "Ville",
                    "Quartier",
                    "Superficie (m²)",
                    "Prix",
                    "Propriétaire",
                    "Tél. propriétaire",
                    "E-mail");

    /** Classeur Excel : en-têtes puis lignes ; une cellule numérique si la valeur est un Number. */
    private static byte[] xlsx(List<String> headers, List<List<Object>> rows) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Workbook wb = new Workbook(out, "Atlas", "1.0");
        Worksheet ws = wb.newWorksheet("Annonces");
        for (int c = 0; c < headers.size(); c++) {
            ws.value(0, c, headers.get(c));
        }
        for (int r = 0; r < rows.size(); r++) {
            List<Object> row = rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                Object v = row.get(c);
                if (v instanceof Number n) {
                    ws.value(r + 1, c, n);
                } else if (v != null) {
                    ws.value(r + 1, c, v.toString());
                }
            }
        }
        wb.finish();
        return out.toByteArray();
    }

    private static final String MAPPING =
            "{\"TITLE\":0,\"CATEGORY\":1,\"TYPE\":2,\"CITY\":3,\"ADDRESS\":4,\"SURFACE\":5,"
                    + "\"PRICE\":6,\"OWNER_NAME\":7,\"OWNER_PHONE\":8,\"OWNER_EMAIL\":9}";

    private ResultActions preview(String org, String role, String name, byte[] bytes)
            throws Exception {
        return mockMvc.perform(
                multipart("/api/v1/annonces/import/preview")
                        .file(
                                new MockMultipartFile(
                                        "file", name, "application/octet-stream", bytes))
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role)));
    }

    private ResultActions importFile(
            String org, String role, String name, byte[] bytes, String mapping, String defaultType)
            throws Exception {
        var request =
                multipart("/api/v1/annonces/import")
                        .file(
                                new MockMultipartFile(
                                        "file", name, "application/octet-stream", bytes))
                        .param("mapping", mapping)
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role));
        if (defaultType != null) {
            request.param("defaultType", defaultType);
        }
        return mockMvc.perform(request);
    }

    private List<Map<String, Object>> listings(String org) {
        entityManager.flush();
        return jdbc.queryForList(
                "SELECT id, title, category, type, city, address, surface, price, currency, status"
                        + " FROM annonce WHERE org_id = ? ORDER BY title",
                org);
    }

    private List<Map<String, Object>> mandates(String org) {
        entityManager.flush();
        return jdbc.queryForList(
                "SELECT d.id, annonce_id, case_type, status_code, c.display_name AS lead_name,"
                        + " c.phone AS lead_phone, c.email AS lead_email, assigned_to FROM dossier d"
                        + " LEFT JOIN contact c ON c.id = d.contact_id WHERE d.org_id = ? ORDER BY"
                        + " c.display_name",
                org);
    }

    private byte[] twoListings() throws Exception {
        return xlsx(
                HEADERS,
                List.of(
                        List.of(
                                "Appartement 3 chambres Gauthier",
                                "Appartement",
                                "Vente",
                                "Casablanca",
                                "Gauthier",
                                120,
                                1850000,
                                "Fatima Zahra Idrissi",
                                "+212661000001",
                                "fz.idrissi@exemple.ma"),
                        java.util.Arrays.asList(
                                null,
                                "Villa",
                                "Location",
                                "Marrakech",
                                "Palmeraie",
                                "450 m²",
                                "25 000 DH",
                                null,
                                null,
                                null)));
    }

    @Test
    void theSameOwnerInOneFile_isOneContact() throws Exception {
        java.util.function.BiFunction<String, String, List<Object>> row =
                (title, name) ->
                        List.of(
                                title,
                                "Appartement",
                                "Vente",
                                "Rabat",
                                "Agdal",
                                80,
                                900000,
                                name,
                                "+212661000009",
                                "agdal@exemple.ma");
        importFile(
                        A,
                        "AGENT",
                        "annonces.xlsx",
                        xlsx(
                                HEADERS,
                                List.of(
                                        row.apply("Agdal 1", "Karim Bennis"),
                                        row.apply("Agdal 2", "karim bennis"),
                                        row.apply("Agdal 3", "Salma Bennis"))),
                        MAPPING,
                        null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(3))
                .andExpect(jsonPath("$.ownersCreated").value(2))
                .andExpect(jsonPath("$.ownersLinked").value(1));
        entityManager.flush();
        // Un couple partage souvent un téléphone : l'autre nom reste une autre personne.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM contact WHERE org_id = ?", Integer.class, A))
                .isEqualTo(2);
    }

    @Test
    void previewProposesAMappingAndWritesNothing() throws Exception {
        preview(A, "AGENT", "annonces.xlsx", twoListings())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.columns[0].header").value("Titre"))
                .andExpect(jsonPath("$.columns[0].suggestedField").value("TITLE"))
                .andExpect(
                        jsonPath("$.columns[0].samples[0]")
                                .value("Appartement 3 chambres Gauthier"))
                .andExpect(jsonPath("$.columns[3].suggestedField").value("CITY"))
                .andExpect(jsonPath("$.columns[5].suggestedField").value("SURFACE"))
                .andExpect(jsonPath("$.columns[5].samples[0]").value("120"))
                .andExpect(jsonPath("$.columns[8].suggestedField").value("OWNER_PHONE"))
                .andExpect(jsonPath("$.fields[?(@.key=='CITY')].required").value(true));
        assertThat(listings(A)).isEmpty();
    }

    @Test
    void listingsAreDraftsAndOwnersBecomeMandateDossiers() throws Exception {
        importFile(A, "AGENT", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(2))
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.ownersCreated").value(1))
                .andExpect(jsonPath("$.errors.length()").value(0));

        List<Map<String, Object>> rows = listings(A);
        assertThat(rows).hasSize(2);
        Map<String, Object> apt = rows.get(0);
        assertThat(apt.get("title")).isEqualTo("Appartement 3 chambres Gauthier");
        assertThat(apt.get("status")).isEqualTo("DRAFT");
        assertThat(apt.get("type")).isEqualTo("SALE");
        assertThat(apt.get("category")).isEqualTo("APARTMENT");
        assertThat(apt.get("currency")).isEqualTo("MAD");
        assertThat(((Number) apt.get("price")).longValue()).isEqualTo(1850000L);
        assertThat(((Number) apt.get("surface")).doubleValue()).isEqualTo(120.0);
        Map<String, Object> villa = rows.get(1);
        assertThat(villa.get("title")).as("titre construit").isEqualTo("Maison à Marrakech");
        assertThat(villa.get("type")).isEqualTo("RENT");
        assertThat(((Number) villa.get("price")).longValue()).isEqualTo(25000L);
        assertThat(((Number) villa.get("surface")).doubleValue()).isEqualTo(450.0);

        List<Map<String, Object>> dossiers = mandates(A);
        assertThat(dossiers).hasSize(1);
        Map<String, Object> mandate = dossiers.get(0);
        assertThat(mandate.get("case_type")).isEqualTo("CRM_MANDATE_SALE");
        assertThat(mandate.get("status_code")).as("état initial du workflow").isNotNull();
        assertThat(((Number) mandate.get("annonce_id")).longValue())
                .isEqualTo(((Number) apt.get("id")).longValue());
        assertThat(mandate.get("lead_name")).isEqualTo("Fatima Zahra Idrissi");
        assertThat(mandate.get("lead_phone")).isEqualTo("+212661000001");
        assertThat(mandate.get("lead_email")).isEqualTo("fz.idrissi@exemple.ma");
        assertThat(mandate.get("assigned_to")).isEqualTo("agent-" + A);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT c.email FROM dossier d JOIN contact_opportunity co ON"
                                        + " co.opportunity_id = d.opportunity_id JOIN contact c ON c.id"
                                        + " = co.contact_id JOIN bien_proprietaire b ON b.id ="
                                        + " co.property_owner_id JOIN annonce a ON a.property_id ="
                                        + " b.property_id AND a.id = d.annonce_id WHERE d.org_id = ?",
                                String.class,
                                A))
                .as("contact du propriétaire relié au bien de l'annonce")
                .isEqualTo("fz.idrissi@exemple.ma");
        Long dossierId = ((Number) mandate.get("id")).longValue();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT role FROM partie_prenante WHERE dossier_id = ?",
                                String.class,
                                dossierId))
                .isEqualTo("OWNER");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM dossier_status_history WHERE dossier_id = ?",
                                Integer.class,
                                dossierId))
                .as("historique de création")
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM outbound_message WHERE org_id = ?",
                                Integer.class,
                                A))
                .as("aucun message au propriétaire")
                .isZero();
    }

    @Test
    void aCorrectedFileCanBeImportedAgainWithoutDuplicates() throws Exception {
        importFile(A, "AGENT", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(jsonPath("$.created").value(2));
        importFile(A, "AGENT", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.ignored").value(2))
                .andExpect(jsonPath("$.lines[0].row").value(2))
                .andExpect(jsonPath("$.lines[0].outcome").value("IGNORED"));
        assertThat(listings(A)).hasSize(2);
        assertThat(mandates(A)).hasSize(1);

        // Une autre agence n'a pas ces annonces : son import n'est pas un doublon.
        importFile(B, "AGENT", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(jsonPath("$.created").value(2));
        assertThat(listings(A)).hasSize(2);
        assertThat(listings(B)).hasSize(2);
    }

    @Test
    void badRowsAreReportedWithTheirSpreadsheetLineAndTheOthersImported() throws Exception {
        byte[] file =
                xlsx(
                        HEADERS,
                        List.of(
                                java.util.Arrays.asList(
                                        "Sans ville",
                                        "Appartement",
                                        "Vente",
                                        null,
                                        null,
                                        80,
                                        900000),
                                List.of("Transaction inconnue", "Appartement", "Viager", "Rabat"),
                                List.of(
                                        "Prix illisible",
                                        "Appartement",
                                        "Vente",
                                        "Rabat",
                                        "Agdal",
                                        90,
                                        "à débattre"),
                                java.util.Arrays.asList(
                                        "Terrain Bouskoura",
                                        "Terrain",
                                        "Vente",
                                        "Bouskoura",
                                        null,
                                        500,
                                        700000,
                                        "Sans téléphone"),
                                List.of(
                                        "Valide",
                                        "Studio",
                                        "Location",
                                        "Tanger",
                                        "Malabata",
                                        35,
                                        4500)));
        importFile(A, "AGENT", "annonces.xlsx", file, MAPPING, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(5))
                .andExpect(jsonPath("$.created").value(2))
                .andExpect(jsonPath("$.ownersCreated").value(0))
                .andExpect(jsonPath("$.errors.length()").value(3))
                .andExpect(jsonPath("$.refused").value(3))
                .andExpect(jsonPath("$.errors[0].row").value(2))
                .andExpect(jsonPath("$.errors[0].column").value("Ville"))
                .andExpect(jsonPath("$.errors[1].row").value(3))
                .andExpect(jsonPath("$.errors[2].row").value(4))
                .andExpect(jsonPath("$.errors[2].column").value("Prix"))
                .andExpect(jsonPath("$.warnings.length()").value(2));
        assertThat(listings(A))
                .extracting(r -> r.get("title"))
                .containsExactly("Terrain Bouskoura", "Valide");
        assertThat(listings(A).get(0).get("category"))
                .as("type de bien inconnu laissé vide")
                .isNull();
        assertThat(mandates(A)).isEmpty();
    }

    @Test
    void frenchExcelCsvWithSemicolonsAndADefaultTransactionIsImported() throws Exception {
        byte[] csv =
                ("Référence;Désignation;Ville;Loyer;Propriétaire;GSM\n"
                                + "R-12;Appartement meublé Agdal;Rabat;\"7 500\";Karim Benani;0661000002\n")
                        .getBytes(Charset.forName("windows-1252"));
        importFile(
                        A,
                        "MANAGER",
                        "export.csv",
                        csv,
                        "{\"TITLE\":1,\"CITY\":2,\"PRICE\":3,\"OWNER_NAME\":4,\"OWNER_PHONE\":5}",
                        "RENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.ownersCreated").value(1));
        assertThat(listings(A).get(0).get("title")).isEqualTo("Appartement meublé Agdal");
        assertThat(listings(A).get(0).get("type")).isEqualTo("RENT");
        assertThat(mandates(A).get(0).get("case_type")).isEqualTo("CRM_MANDATE_RENT");
    }

    @Test
    void anIncompleteMappingOrAnUnreadableFileIsRefusedAndNothingWritten() throws Exception {
        byte[] file = twoListings();
        importFile(A, "AGENT", "annonces.xlsx", file, "{\"TITLE\":0}", "SALE")
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xlsx", file, "{\"TITLE\":0,\"CITY\":3}", null)
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xlsx", file, "{\"TITLE\":0,\"CITY\":0}", "SALE")
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xlsx", file, "{\"CITY\":42}", "SALE")
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xlsx", file, "{\"PRIX\":1,\"CITY\":3}", "SALE")
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xlsx", file, "pas du json", "SALE")
                .andExpect(status().isBadRequest());
        importFile(A, "AGENT", "annonces.xls", file, MAPPING, null)
                .andExpect(status().isBadRequest());
        preview(A, "AGENT", "annonces.xlsx", "pas un classeur".getBytes())
                .andExpect(status().isBadRequest());
        preview(A, "AGENT", "vide.csv", new byte[0]).andExpect(status().isBadRequest());
        assertThat(listings(A)).isEmpty();
        assertThat(mandates(A)).isEmpty();
    }

    @Test
    void ownersAndReadOnlyAgenciesImportNothing() throws Exception {
        importFile(A, "OWNER", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(status().isForbidden());
        preview(A, "OWNER", "annonces.xlsx", twoListings()).andExpect(status().isForbidden());
        agencies.readOnly(A);
        importFile(A, "AGENT", "annonces.xlsx", twoListings(), MAPPING, null)
                .andExpect(status().isPaymentRequired());
        assertThat(listings(A)).isEmpty();
    }
}
