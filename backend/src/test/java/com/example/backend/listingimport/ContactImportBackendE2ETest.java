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
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Import de contacts seuls ({@code /api/v1/contacts/import}) : aucun dossier, aucune fusion. */
@BackendE2ETest
class ContactImportBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-CIMPORT-A";
    private static final String B = "ORG-CIMPORT-B";
    private static final String MAPPING = "{\"NAME\":0,\"PHONE\":1,\"EMAIL\":2}";
    private static final String CSV =
            "Nom;Téléphone;E-mail\n"
                    + "Nadia Bennis;0661 00 00 01;NADIA@exemple.ma\n"
                    + "nadia bennis;0661000001;\n"
                    + "Karim Bennis;0661000001;\n"
                    + "Sans coordonnées;;\n"
                    + ";0661000009;\n"
                    + "Mauvais numéro;12;\n";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private ResultActions send(String path, String org, String role, String mapping)
            throws Exception {
        var request =
                (switch (path) {
                            case "" -> multipart("/api/v1/contacts/import");
                            case "/simulate" -> multipart("/api/v1/contacts/import/simulate");
                            default -> multipart("/api/v1/contacts/import/preview");
                        })
                        .file(
                                new MockMultipartFile(
                                        "file",
                                        "contacts.csv",
                                        "text/csv",
                                        CSV.getBytes(StandardCharsets.UTF_8)));
        if (mapping != null) {
            request.param("mapping", mapping);
        }
        ResultActions result =
                mockMvc.perform(
                        request.header(TENANT_HEADER, org)
                                .with(asUser(org, role.toLowerCase() + "-" + org, role)));
        entityManager.flush();
        return result;
    }

    private int count(String table, String org) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE org_id = ?", Integer.class, org);
    }

    @Test
    void previewProposesTheColumns_andWritesNothing() throws Exception {
        send("/preview", A, "MANAGER", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(6))
                .andExpect(jsonPath("$.columns[0].suggestedField").value("NAME"))
                .andExpect(jsonPath("$.columns[1].suggestedField").value("PHONE"))
                .andExpect(jsonPath("$.columns[2].suggestedField").value("EMAIL"));
        assertThat(count("contact", A)).isZero();
    }

    @Test
    void simulationGivesTheSameCounters_andWritesNothing() throws Exception {
        send("/simulate", A, "MANAGER", MAPPING)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.simulation").value(true))
                .andExpect(jsonPath("$.created").value(3))
                .andExpect(jsonPath("$.ignored").value(1))
                .andExpect(jsonPath("$.refused").value(2));
        assertThat(count("contact", A)).isZero();
        send("/simulate", A, "ACCOUNTANT", MAPPING).andExpect(status().isForbidden());
    }

    @Test
    void contactsAreCreatedOnce_withoutDossierNorConsent() throws Exception {
        send("", A, "MANAGER", MAPPING)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRows").value(6))
                .andExpect(jsonPath("$.created").value(3))
                .andExpect(jsonPath("$.ignored").value(1))
                .andExpect(jsonPath("$.refused").value(2))
                .andExpect(jsonPath("$.warnings.length()").value(2))
                .andExpect(jsonPath("$.errors.length()").value(2));
        // Un numéro illisible est gardé tel quel et signalé, jamais refusé pour ce seul motif
        // (SF-31, R-QDD-01).
        assertThat(count("contact", A)).isEqualTo(3);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT phone FROM contact WHERE org_id = ? AND display_name ="
                                        + " 'Mauvais numéro'",
                                String.class,
                                A))
                .isEqualTo("12");
        assertThat(count("dossier", A)).isZero();
        assertThat(count("consentement", A)).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT phone FROM contact WHERE org_id = ? AND display_name ="
                                        + " 'Nadia Bennis'",
                                String.class,
                                A))
                .isEqualTo("+212661000001");

        // Même fichier renvoyé : plus rien à créer. Une autre agence a ses propres contacts.
        send("", A, "MANAGER", MAPPING)
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.ignored").value(4));
        send("", B, "MANAGER", MAPPING).andExpect(jsonPath("$.created").value(3));
        assertThat(count("contact", A)).isEqualTo(3);
    }

    @Test
    void incompleteMapping_accountantAndReadOnlyAgency_areRefused() throws Exception {
        send("", A, "MANAGER", "{\"NAME\":0}").andExpect(status().isBadRequest());
        send("", A, "MANAGER", "{\"INCONNU\":0}").andExpect(status().isBadRequest());
        send("", A, "ACCOUNTANT", MAPPING).andExpect(status().isForbidden());
        agencies.readOnly(A);
        send("", A, "MANAGER", MAPPING).andExpect(status().isPaymentRequired());
        assertThat(count("contact", A)).isZero();
    }
}
