package com.example.backend.agenda;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.OpenSlot;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Double clic ou deux écrans : validé pour de vrai, puis l'agence de test est effacée. */
@BackendE2ETest
class AgendaConcurrencyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "AGENDA-SIMULTANE";

    @Autowired private DossierRepository dossiers;
    @Autowired private AgencyStates states;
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

    private Dossier dossier(String name) {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setLeadName(name);
        d.setLeadPhone("+212688" + System.nanoTime() % 1_000_000);
        d.setStatus(DossierStatus.NEW);
        d.setStatusCode("CRM_NEW");
        return dossiers.save(d);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void quatre_enregistrements_simultanes_un_seul_rendez_vous() throws Exception {
        states.agency(ORG);
        LocalDateTime at = OpenSlot.in(3, 10);
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Long dossier = dossier("Client " + i).getId();
            calls.add(
                    () ->
                            mockMvc.perform(
                                            post("/api/v1/appointments")
                                                    .header(TENANT_HEADER, ORG)
                                                    .with(asUser(ORG, "agenda-agent", "AGENT"))
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content(
                                                            "{\"dossierId\":%d,\"startTime\":\"%s:00\",\"endTime\":\"%s:00\"}"
                                                                    .formatted(
                                                                            dossier,
                                                                            at,
                                                                            at.plusHours(1))))
                                    .andReturn()
                                    .getResponse()
                                    .getStatus());
        }
        List<Integer> answers = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (Future<Integer> f : pool.invokeAll(calls)) {
                answers.add(f.get());
            }
        }

        assertThat(answers).containsExactlyInAnyOrder(201, 409, 409, 409);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM appointment WHERE org_id = ?",
                                Integer.class,
                                ORG))
                .isEqualTo(1);
    }
}
