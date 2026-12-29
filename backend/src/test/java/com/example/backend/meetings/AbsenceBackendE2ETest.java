package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Absences des membres (SF-32, UC-MTG1). */
class AbsenceBackendE2ETest extends MeetingTestBase {

    private static final LocalDate DAY = OpenSlot.in(3, 10).toLocalDate();

    @Autowired private MemberAbsenceRepository absences;

    private ResultActions declare(Who who, Who member, LocalDate from, LocalDate to, String reason)
            throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("userId", member.id());
        in.put("startDate", from.toString());
        in.put("endDate", to.toString());
        in.put("reason", reason);
        return call(who, post("/api/v1/absences").content(objectMapper.writeValueAsString(in)));
    }

    private JsonNode seenBy(Who who) throws Exception {
        return json(
                call(
                                who,
                                get("/api/v1/absences")
                                        .param("from", DAY.minusDays(1).toString())
                                        .param("to", DAY.plusDays(5).toString()))
                        .andExpect(status().isOk()));
    }

    @Test
    void agentDeclaresOnlyHisOwnAbsence() throws Exception {
        declare(OMAR, OMAR, DAY, DAY.plusDays(1), "LEAVE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.absence.userName").value("Nom mt-omar"))
                .andExpect(jsonPath("$.absence.canRemove").value(true));
        declare(OMAR, SALMA, DAY, DAY, "LEAVE")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_NOT_YOURS")));
        assertThat(notifications(OMAR)).isZero();
    }

    @Test
    void managerDeclaresForAgentNotForAdmin() throws Exception {
        declare(NADIA, OMAR, DAY, DAY, "TRAINING").andExpect(status().isCreated());
        assertThat(notifications(OMAR)).isEqualTo(1);
        declare(NADIA, CHEF, DAY, DAY, "LEAVE").andExpect(status().isForbidden());
        declare(CHEF, NADIA, DAY, DAY, "LEAVE").andExpect(status().isCreated());
    }

    @Test
    void formerMemberCannotReceiveAnAbsence() throws Exception {
        declare(NADIA, PARTI, DAY, DAY, "LEAVE").andExpect(status().isBadRequest());
    }

    @Test
    void reasonIsReadByOwnerAndManagementOnly() throws Exception {
        declare(OMAR, OMAR, DAY, DAY, "LEAVE").andExpect(status().isCreated());
        JsonNode colleague = seenBy(SALMA);
        assertThat(colleague).hasSize(1);
        assertThat(colleague.get(0).has("reason")).isFalse();
        assertThat(colleague.get(0).path("canRemove").asBoolean()).isFalse();
        assertThat(seenBy(OMAR).get(0).path("reason").asText()).isEqualTo("LEAVE");
        assertThat(seenBy(NADIA).get(0).path("reason").asText()).isEqualTo("LEAVE");
    }

    @Test
    void managerDoesNotReadTheAdminsReason() throws Exception {
        declare(CHEF, CHEF, DAY, DAY, "OTHER").andExpect(status().isCreated());
        assertThat(seenBy(NADIA).get(0).has("reason")).isFalse();
    }

    @Test
    void healthReasonIsRefused() throws Exception {
        for (String reason : new String[] {"SICK", "Grippe", null}) {
            declare(OMAR, OMAR, DAY, DAY, reason)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("ABSENCE_REASON")));
        }
        assertThat(absences.count()).isZero();
    }

    @Test
    void overlappingAbsenceIsRefused() throws Exception {
        declare(OMAR, OMAR, DAY, DAY.plusDays(2), "LEAVE").andExpect(status().isCreated());
        declare(NADIA, OMAR, DAY.plusDays(2), DAY.plusDays(4), "TRAINING")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ABSENCE_OVERLAP")));
        declare(OMAR, OMAR, DAY.plusDays(3), DAY.plusDays(4), "LEAVE")
                .andExpect(status().isCreated());
        declare(SALMA, SALMA, DAY, DAY, "LEAVE").andExpect(status().isCreated());
    }

    @Test
    void datesAreBounded() throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate[][] wrong = {
            {DAY, DAY.minusDays(1)},
            {DAY, DAY.plusDays(60)},
            {today.plusMonths(12).plusDays(1), today.plusMonths(12).plusDays(1)},
            {today.minusDays(3), today.minusDays(1)},
        };
        for (LocalDate[] d : wrong) {
            declare(OMAR, OMAR, d[0], d[1], "LEAVE")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(containsString("ABSENCE_DATES")));
        }
        declare(OMAR, OMAR, DAY, DAY.plusDays(59), "LEAVE").andExpect(status().isCreated());
    }

    @Test
    void existingAppointmentIsListedAndKept() throws Exception {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Client Prévu").persist();
        d.setAssignedTo(OMAR.id());
        fresh();
        Map<String, Object> in =
                Map.of(
                        "dossierId", d.getId(),
                        "startTime", iso(DAY.atTime(10, 0)),
                        "endTime", iso(DAY.atTime(11, 0)),
                        "assignedTo", OMAR.id());
        call(OMAR, post("/api/v1/appointments").content(objectMapper.writeValueAsString(in)))
                .andExpect(status().isCreated());

        declare(OMAR, OMAR, DAY, DAY, "LEAVE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointments.length()").value(1))
                .andExpect(jsonPath("$.appointments[0].title").value("Client Prévu"))
                .andExpect(jsonPath("$.meetings.length()").value(0));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM appointment WHERE org_id = ?",
                                String.class,
                                ORG))
                .isEqualTo("SCHEDULED");
    }

    @Test
    void appointmentOnAColleaguesDossierIsListedWithoutItsName() throws Exception {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Client Repris").persist();
        d.setAssignedTo(SALMA.id());
        fresh();
        Map<String, Object> in =
                Map.of(
                        "dossierId", d.getId(),
                        "startTime", iso(DAY.atTime(10, 0)),
                        "endTime", iso(DAY.atTime(11, 0)),
                        "assignedTo", OMAR.id());
        call(NADIA, post("/api/v1/appointments").content(objectMapper.writeValueAsString(in)))
                .andExpect(status().isCreated());
        call(CHEF, put("/api/v1/team/settings").content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());

        declare(OMAR, OMAR, DAY, DAY, "LEAVE")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.appointments.length()").value(1))
                .andExpect(jsonPath("$.appointments[0].title").doesNotExist());
    }

    @Test
    void ownerAndManagementRemoveIt() throws Exception {
        long id = json(declare(OMAR, OMAR, DAY, DAY, "LEAVE")).path("absence").path("id").asLong();
        call(SALMA, delete("/api/v1/absences/" + id))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_NOT_YOURS: seuls")));
        call(AILLEURS, delete("/api/v1/absences/" + id)).andExpect(status().isNotFound());
        call(NADIA, delete("/api/v1/absences/" + id)).andExpect(status().isNoContent());
        assertThat(absences.count()).isZero();
    }

    @Test
    void pastAbsenceStays() throws Exception {
        MemberAbsence past = new MemberAbsence();
        past.setOrgId(ORG);
        past.setUserId(OMAR.id());
        past.setStartDate(LocalDate.now().minusDays(4));
        past.setEndDate(LocalDate.now().minusDays(1));
        past.setReason(AbsenceReason.LEAVE);
        Long id = absences.saveAndFlush(past).getId();
        call(OMAR, delete("/api/v1/absences/" + id))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("ABSENCE_PAST")));
    }

    @Test
    void otherAgencySeesNothing() throws Exception {
        declare(OMAR, OMAR, DAY, DAY, "LEAVE").andExpect(status().isCreated());
        assertThat(seenBy(AILLEURS)).isEmpty();
    }

    @Test
    void accountantOwnerAndPlatformAreRefused() throws Exception {
        for (Who w :
                new Who[] {
                    COMPTA, new Who("mt-owner", "OWNER"), new Who("mt-atlas", "SUPER_ADMIN")
                }) {
            declare(w, OMAR, DAY, DAY, "LEAVE").andExpect(status().isForbidden());
            call(w, get("/api/v1/absences").param("from", "" + DAY).param("to", "" + DAY))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void readOnlyAgencyWritesNothing() throws Exception {
        states.readOnly(ORG);
        declare(OMAR, OMAR, DAY, DAY, "LEAVE").andExpect(status().isPaymentRequired());
        assertThat(seenBy(OMAR)).isEmpty();
    }

    @Test
    void moduleOffAnswers403() throws Exception {
        states.moduleOff(ORG, Feature.MODULE_MEETING);
        try {
            declare(OMAR, OMAR, DAY, DAY, "LEAVE")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value(containsString("FEATURE_DISABLED")));
        } finally {
            // L'état des modules est gardé en mémoire : il survivrait à l'annulation du test.
            states.moduleOn(ORG, Feature.MODULE_MEETING);
        }
    }
}
