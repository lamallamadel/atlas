package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.TaskRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** « Supprimer » un dossier l'archive : masqué partout, rien d'effacé, restaurable. */
@BackendE2ETest
@Transactional
class DossierArchiveBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-ARCHIVE";
    private static final String OTHER = "ORG-ARCHIVE-B";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private TaskRepository tasks;
    @Autowired private EntityManager em;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void archivedDossier_disappearsWithItsContent_thenComesBackWhole() throws Exception {
        Dossier dossier = dossier();
        testDataBuilder.messageBuilder().withOrgId(ORG).withDossier(dossier).persist();
        appointment(dossier, LocalDateTime.now().minusDays(2), AppointmentStatus.COMPLETED);
        long task = task(dossier);
        sync();

        call(post(url(dossier) + "/archive"), "ADMIN").andExpect(status().isNoContent());
        sync();
        call(get(url(dossier)), "ADMIN").andExpect(status().isNotFound());
        call(get("/api/v1/dossiers"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        call(get("/api/v1/appointments"), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        assertThat(tasks.findById(task)).isEmpty();
        assertThat(count("message", dossier)).as("rien n'est effacé").isEqualTo(1);
        assertThat(count("appointment", dossier)).isEqualTo(1);

        call(get("/api/v1/dossiers/archived"), "PRO").andExpect(status().isForbidden());
        call(get("/api/v1/dossiers/archived"), "ADMIN")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].leadName").value("Salma Archive"))
                .andExpect(jsonPath("$[0].archivedAt").exists());
        asOther(get("/api/v1/dossiers/archived")).andExpect(jsonPath("$.length()").value(0));
        asOther(post(url(dossier) + "/restore")).andExpect(status().isNotFound());

        call(post(url(dossier) + "/restore"), "PRO").andExpect(status().isForbidden());
        call(post(url(dossier) + "/restore"), "ADMIN").andExpect(status().isNoContent());
        sync();
        call(get(url(dossier)), "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.leadName").value("Salma Archive"));
        assertThat(tasks.findById(task)).map(TaskEntity::getTitle).contains("Rappeler");
        call(post(url(dossier) + "/restore"), "ADMIN").andExpect(status().isNotFound());
    }

    @Test
    void upcomingAppointment_blocksTheArchive() throws Exception {
        Dossier dossier = dossier();
        appointment(dossier, LocalDateTime.now().plusDays(2), AppointmentStatus.SCHEDULED);
        sync();
        call(post(url(dossier) + "/archive"), "PRO").andExpect(status().isForbidden());
        call(post(url(dossier) + "/archive"), "ADMIN").andExpect(status().isConflict());
        call(get(url(dossier)), "ADMIN").andExpect(status().isOk());
    }

    @Test
    void dossierWithAFeeRequest_cannotBeArchived() throws Exception {
        Dossier dossier = dossier();
        sync();
        jdbc.update(
                "INSERT INTO fee_invoice_request (org_id, dossier_id, kind, status, total_ht_cents,"
                        + " total_tva_cents, total_ttc_cents, paid_cents, created_at, updated_at)"
                        + " VALUES (?, ?, 'INVOICE', 'DRAFT', 0, 0, 0, 0, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                ORG,
                dossier.getId());
        call(delete(url(dossier)), "ADMIN").andExpect(status().isConflict());
    }

    private Dossier dossier() {
        return testDataBuilder
                .dossierBuilder()
                .withOrgId(ORG)
                .withLeadName("Salma Archive")
                .withLeadPhone("+212633990011")
                .persist();
    }

    private void appointment(Dossier dossier, LocalDateTime start, AppointmentStatus status) {
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(ORG)
                .withDossier(dossier)
                .withTimeRange(start, start.plusHours(1))
                .withStatus(status)
                .persist();
    }

    private long task(Dossier dossier) {
        em.flush();
        jdbc.update(
                "INSERT INTO task (org_id, dossier_id, title, priority, status, created_at,"
                    + " updated_at) VALUES (?, ?, 'Rappeler', 'MEDIUM', 'TODO', CURRENT_TIMESTAMP,"
                    + " CURRENT_TIMESTAMP)",
                ORG,
                dossier.getId());
        return jdbc.queryForObject(
                "SELECT id FROM task WHERE dossier_id = ?", Long.class, dossier.getId());
    }

    private int count(String table, Dossier dossier) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE dossier_id = ?",
                Integer.class,
                dossier.getId());
    }

    private static String url(Dossier dossier) {
        return "/api/v1/dossiers/" + dossier.getId();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String role)
            throws Exception {
        return mockMvc.perform(
                request.header("X-Org-Id", ORG)
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(asUser(ORG, "archive-user", role)));
    }

    private ResultActions asOther(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(
                request.header("X-Org-Id", OTHER).with(asUser(OTHER, "archive-b", "ADMIN")));
    }

    private void sync() {
        em.flush();
        em.clear();
    }
}
