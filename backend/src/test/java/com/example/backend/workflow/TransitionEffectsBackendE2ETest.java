package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.invariants.DataInvariants;
import com.example.backend.repository.DossierRepository;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Effets d'un changement de statut qui ne se produisent qu'après le commit (lot T1) : issue
 * enregistrée à la clôture, conditions suspensives posées au compromis signé. Les autres tests E2E
 * tournent dans une transaction annulée à la fin, où ces écouteurs ne se déclenchent jamais : ici
 * chaque requête est réellement validée, puis l'agence de test est effacée.
 */
@BackendE2ETest
class TransitionEffectsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "T1-EFFETS";

    @Autowired private DossierRepository dossierRepository;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void deleteTheTestAgency() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        // Plusieurs passes : l'ordre des clés étrangères n'est pas connu d'avance.
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", ORG);
                } catch (DataAccessException fkStillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    private Dossier dossier(String caseType, String code, DossierStatus projection) {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType(caseType);
        d.setLeadName("Effets " + code);
        d.setLeadPhone("+212688" + System.nanoTime() % 1_000_000);
        d.setStatus(projection);
        d.setStatusCode(code);
        return dossierRepository.save(d);
    }

    private void move(Dossier d, String statusCode, String extraJson) throws Exception {
        mockMvc.perform(
                        patch("/api/v1/dossiers/" + d.getId() + "/status")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "effets-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"" + statusCode + "\"" + extraJson + "}"))
                .andExpect(status().isOk());
    }

    private void assertCoherent() {
        assertThat(new DataInvariants(jdbc).check()).isEmpty();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void wonLead_recordsItsOutcome() throws Exception {
        Dossier d = dossier("CRM_LEAD_BUY", "CRM_NEW", DossierStatus.NEW);
        move(d, "CRM_QUALIFIED", "");
        move(d, "CRM_VISIT_PLANNED", "");
        mockMvc.perform(
                        post("/api/v1/dossiers/" + d.getId() + "/sale")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "effets-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"wonReason\":\"SIGNED\",\"finalPrice\":900000,"
                                                + "\"closedOn\":\""
                                                + java.time.LocalDate.now()
                                                + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(
                        jdbc.queryForList(
                                "SELECT outcome FROM dossier_outcome WHERE dossier_id = ?",
                                String.class,
                                d.getId()))
                .containsExactly("WON");
        assertThat(
                        jdbc.queryForList(
                                "SELECT to_code FROM dossier_status_history WHERE dossier_id = ?"
                                        + " ORDER BY id",
                                String.class,
                                d.getId()))
                .containsExactly("CRM_QUALIFIED", "CRM_VISIT_PLANNED", "CRM_CLOSED_WON");
        assertCoherent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void lostLead_recordsItsOutcomeAndReason() throws Exception {
        Dossier d = dossier("CRM_LEAD_RENT", "CRM_NEW", DossierStatus.NEW);
        move(d, "CRM_CLOSED_LOST", ",\"lossReason\":\"PRICE_TOO_HIGH\"");

        assertThat(
                        jdbc.queryForList(
                                "SELECT outcome || ':' || COALESCE(reason_code, '') FROM"
                                        + " dossier_outcome WHERE dossier_id = ?",
                                String.class,
                                d.getId()))
                .containsExactly("LOST:PRICE_TOO_HIGH");
        assertCoherent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void signedCompromise_startsTheClosingConditions() throws Exception {
        Dossier d = dossier("CRM_MANDATE_SALE", "CRM_OFFER_RECEIVED", DossierStatus.APPOINTMENT);
        move(d, "CRM_COMPROMISE_SIGNED", "");

        Integer conditions =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM closing_condition WHERE dossier_id = ? AND org_id = ?",
                        Integer.class,
                        d.getId(),
                        ORG);
        assertThat(conditions).as("conditions suspensives posées au compromis").isPositive();
        assertThat(
                        jdbc.queryForList(
                                "SELECT outcome FROM dossier_outcome WHERE dossier_id = ?",
                                String.class,
                                d.getId()))
                .as("pas encore d'issue : le dossier reste ouvert")
                .isEmpty();

        mockMvc.perform(
                        post("/api/v1/dossiers/" + d.getId() + "/sale")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "effets-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"finalPrice\":900000,\"closedOn\":\""
                                                + java.time.LocalDate.now()
                                                + "\"}"))
                .andExpect(status().isNoContent());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM task WHERE dossier_id = ? AND status IN"
                                        + " ('TODO', 'IN_PROGRESS')",
                                Integer.class,
                                d.getId()))
                .as("les tâches des conditions suspensives se ferment avec l'affaire")
                .isZero();
        assertThat(
                        jdbc.queryForList(
                                "SELECT outcome FROM dossier_outcome WHERE dossier_id = ?",
                                String.class,
                                d.getId()))
                .containsExactly("WON");
        assertCoherent();
    }
}
