package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Double clic sur « Ajouter aux tâches » : validé pour de vrai, puis l'agence est effacée. */
@BackendE2ETest
class MeetingReportConcurrencyBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "MEETING-SIMULTANE";

    @Autowired private AgencyStates states;
    @Autowired private JdbcTemplate jdbc;

    @AfterEach
    void deleteTheTestAgency() {
        states.erase(ORG);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSendsCreateNoDuplicate() throws Exception {
        states.agency(ORG);
        Timestamp now = Timestamp.valueOf(LocalDateTime.now().withNano(0));
        Timestamp end = Timestamp.valueOf(LocalDateTime.now().withNano(0).plusHours(1));
        jdbc.update(
                "INSERT INTO meeting (org_id, title, start_time, end_time, status, host_id,"
                        + " join_code, room_key, created_at, updated_at) VALUES (?, 'Point', ?, ?,"
                        + " 'ENDED', 'hote', 'SIMU-0001', 'salle-simultanee', ?, ?)",
                ORG,
                now,
                end,
                now,
                now);
        Long id = jdbc.queryForObject("SELECT id FROM meeting WHERE org_id = ?", Long.class, ORG);
        for (String title : new String[] {"Une", "Deux"}) {
            jdbc.update(
                    "INSERT INTO meeting_action (org_id, meeting_id, title, assignee_id, due_date,"
                            + " created_at, updated_at) VALUES (?, ?, ?, 'hote', ?, ?, ?)",
                    ORG,
                    id,
                    title,
                    LocalDate.now(),
                    now,
                    now);
        }
        Callable<Integer> send =
                () ->
                        objectMapper
                                .readTree(
                                        mockMvc.perform(
                                                        post("/api/v1/meetings/"
                                                                        + id
                                                                        + "/actions/tasks")
                                                                .header(TENANT_HEADER, ORG)
                                                                .contentType(
                                                                        MediaType.APPLICATION_JSON)
                                                                .with(asUser(ORG, "hote", "AGENT")))
                                                .andReturn()
                                                .getResponse()
                                                .getContentAsString())
                                .path("created")
                                .asInt(-1);
        int created = 0;
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (Future<Integer> f : pool.invokeAll(Collections.nCopies(4, send))) {
                assertThat(f.get()).isNotNegative();
                created += f.get();
            }
        }
        assertThat(created).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM task WHERE org_id = ?", Integer.class, ORG))
                .isEqualTo(2);
    }
}
