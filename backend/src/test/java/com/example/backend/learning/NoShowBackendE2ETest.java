package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/** SF-27 A17 : « Absent » se constate après coup, et sert au modèle d'absences. */
@BackendE2ETest
class NoShowBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ABSENT";

    @MockitoBean private ConversionModelClient models;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AgencyStates agencies;
    @Autowired private NoShowModel model;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;
    private Dossier dossier;

    @BeforeEach
    void seed() {
        agencies.active(A);
        dossier = data.dossierBuilder().withOrgId(A).withLeadName("Salma Test").persist();
    }

    private AppointmentEntity at(LocalDateTime start, AppointmentStatus status) {
        AppointmentEntity a =
                data.appointmentBuilder()
                        .withOrgId(A)
                        .withDossier(dossier)
                        .withStartTime(start)
                        .withEndTime(start.plusHours(1))
                        .withStatus(status)
                        .withAssignedTo("nadia")
                        .persist();
        em.flush();
        return a;
    }

    private ResultActions mark(AppointmentEntity a, String user, String role) throws Exception {
        return mockMvc.perform(
                put("/api/v1/appointments/" + a.getId())
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, user, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"NO_SHOW\"}"));
    }

    private String stored(AppointmentEntity a) {
        em.flush();
        return jdbc.queryForObject(
                "SELECT status FROM appointment WHERE id = ?", String.class, a.getId());
    }

    @Test
    void theAgentNotesAnAbsenceOnceTheAppointmentIsOver() throws Exception {
        AppointmentEntity past =
                at(LocalDateTime.now().minusDays(1), AppointmentStatus.SCHEDULED);
        mark(past, "nadia", "AGENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"));
        assertThat(stored(past)).isEqualTo("NO_SHOW");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM activity WHERE dossier_id = ? AND"
                                        + " type = 'APPOINTMENT_NO_SHOW'",
                                Integer.class,
                                dossier.getId()))
                .isEqualTo(1);
    }

    @Test
    void neverBeforeItsEndNorForAColleague() throws Exception {
        AppointmentEntity future =
                at(LocalDateTime.now().plusDays(2), AppointmentStatus.SCHEDULED);
        mark(future, "nadia", "AGENT").andExpect(status().isBadRequest());
        AppointmentEntity past =
                at(LocalDateTime.now().minusDays(1), AppointmentStatus.SCHEDULED);
        mark(past, "omar", "AGENT").andExpect(status().isForbidden());
        assertThat(stored(past)).isEqualTo("SCHEDULED");
    }

    @Test
    void theSameVariablesTrainAndPredictAndKnowNothingOfTheOutcome() {
        LocalDateTime start = LocalDateTime.of(2026, 6, 10, 11, 0);
        NoShowFeatures.Appointment a =
                new NoShowFeatures.Appointment(
                        start.minusDays(4), start, start.plusHours(1), true, false);
        Map<String, Double> f =
                NoShowFeatures.of(
                        a,
                        List.of(
                                new NoShowFeatures.Visit(start.minusDays(10), "NO_SHOW"),
                                // Après la prise du rendez-vous : pas encore connu.
                                new NoShowFeatures.Visit(start.minusDays(1), "NO_SHOW"),
                                new NoShowFeatures.Visit(start, "NO_SHOW")));
        assertThat(f)
                .containsEntry("past_no_shows", 1.0)
                .containsEntry("lead_days", 4.0)
                .containsEntry("from_portal", 1.0);
    }

    @Test
    void withoutEnoughAppointmentsNothingIsSentAndTheRiskStaysAverage() {
        AppointmentEntity a = at(LocalDateTime.now().minusDays(1), AppointmentStatus.NO_SHOW);
        assertThat(model.trainingSet()).anyMatch(s -> Integer.valueOf(1).equals(s.get("label")));
        assertThat(model.train()).isEqualTo("insufficient_data");
        verify(models, never()).trainNoShow(any());

        assertThat(model.predict(A, a.getId())).isEqualTo(NoShowModel.DEFAULT);
        when(models.predictNoShow(any())).thenReturn(Map.of("probability", 0.62));
        assertThat(model.predict(A, a.getId())).isEqualTo(0.62);
    }
}
