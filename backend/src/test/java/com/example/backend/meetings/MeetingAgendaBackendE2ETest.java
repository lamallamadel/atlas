package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Réunions et absences dans l'agenda (SF-32, EX-MTG-004, 014 et 015). */
class MeetingAgendaBackendE2ETest extends MeetingTestBase {

    private static final LocalDateTime TEN = OpenSlot.in(3, 10);
    private static final LocalDate DAY = TEN.toLocalDate();

    @Autowired private OrganizationSettingsRepository settings;

    private String text(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    private long meeting(Who host, LocalDateTime start, Who... guests) throws Exception {
        Map<String, Object> in =
                Map.of(
                        "title", "Point secret",
                        "startTime", iso(start),
                        "endTime", iso(start.plusHours(1)),
                        "participants", Stream.of(guests).map(Who::id).toList());
        return json(call(host, post("/api/v1/meetings").content(text(in)))
                        .andExpect(status().isCreated()))
                .path("meeting")
                .path("id")
                .asLong();
    }

    private void absent(Who who) throws Exception {
        call(
                        who,
                        post("/api/v1/absences")
                                .content(
                                        text(
                                                Map.of(
                                                        "startDate", DAY,
                                                        "endDate", DAY,
                                                        "reason", "LEAVE"))))
                .andExpect(status().isCreated());
    }

    private ResultActions appointment(Who who, LocalDateTime start) throws Exception {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Client").persist();
        d.setAssignedTo(who.id());
        fresh();
        return call(
                who,
                post("/api/v1/appointments")
                        .content(
                                text(
                                        Map.of(
                                                "dossierId", d.getId(),
                                                "startTime", iso(start),
                                                "endTime", iso(start.plusMinutes(30)),
                                                "assignedTo", who.id()))));
    }

    private static void taken(ResultActions r) throws Exception {
        r.andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("AGENDA_CONFLICT")));
    }

    private List<JsonNode> agenda(Who reader, Who owner) throws Exception {
        List<JsonNode> out = new ArrayList<>();
        json(call(
                                reader,
                                get("/api/v1/agenda")
                                        .param("from", iso(DAY.atStartOfDay()))
                                        .param("to", iso(DAY.plusDays(1).atStartOfDay())))
                        .andExpect(status().isOk()))
                .forEach(
                        e -> {
                            if (owner.id().equals(e.path("userId").asText())) {
                                out.add(e);
                            }
                        });
        return out;
    }

    // ------------------------------------------------------------------ créneaux

    @Test
    void meetingBlocksAppointmentsOfEveryoneComing() throws Exception {
        meeting(OMAR, TEN, SALMA);
        taken(appointment(OMAR, TEN.plusMinutes(30)));
        taken(appointment(SALMA, TEN));
        appointment(SALMA, TEN.plusHours(1)).andExpect(status().isCreated());
        appointment(NADIA, TEN).andExpect(status().isCreated());
    }

    @Test
    void declinedOrCancelledMeetingFreesTheSlot() throws Exception {
        long id = meeting(OMAR, TEN, SALMA);
        call(
                        SALMA,
                        put("/api/v1/meetings/" + id + "/reply")
                                .content(text(Map.of("reply", "DECLINED"))))
                .andExpect(status().isOk());
        appointment(SALMA, TEN).andExpect(status().isCreated());
        taken(appointment(OMAR, TEN));
        call(OMAR, post("/api/v1/meetings/" + id + "/cancel")).andExpect(status().isOk());
        appointment(OMAR, TEN).andExpect(status().isCreated());
    }

    @Test
    void absenceBlocksTheWholeDayAndNothingElse() throws Exception {
        absent(OMAR);
        taken(appointment(OMAR, DAY.atTime(9, 0)));
        taken(appointment(OMAR, DAY.atTime(18, 30)));
        appointment(OMAR, OpenSlot.in(8, 9)).andExpect(status().isCreated());
    }

    @Test
    void personalSlotCannotOverlapAMeeting() throws Exception {
        meeting(OMAR, TEN, SALMA);
        taken(
                call(
                        SALMA,
                        post("/api/v1/agenda/blocks")
                                .content(
                                        text(
                                                Map.of(
                                                        "title", "Dentiste",
                                                        "startTime", iso(TEN),
                                                        "endTime", iso(TEN.plusHours(1)))))));
    }

    @Test
    void existingAppointmentStaysEditableUnderANewMeeting() throws Exception {
        long id = json(appointment(SALMA, TEN).andExpect(status().isCreated())).path("id").asLong();
        meeting(OMAR, TEN, SALMA);
        call(
                        SALMA,
                        put("/api/v1/appointments/" + id)
                                .content(text(Map.of("notes", "Apporter les clés"))))
                .andExpect(status().isOk());
        taken(
                call(
                        SALMA,
                        put("/api/v1/appointments/" + id)
                                .content(
                                        text(
                                                Map.of(
                                                        "startTime", iso(TEN.plusMinutes(15)),
                                                        "endTime", iso(TEN.plusMinutes(45)))))));
    }

    @Test
    void onlineVisitsAvoidMeetingsAndAbsences() throws Exception {
        Annonce a = listing();
        directory(ORG, OMAR, SALMA);
        assertThat(visitTimes(a)).contains("10:00", "11:00");
        meeting(OMAR, TEN, SALMA);
        assertThat(visitTimes(a)).doesNotContain("10:00").contains("09:00", "11:00");
        absent(OMAR);
        assertThat(visitTimes(a)).contains("11:00");
        absent(SALMA);
        assertThat(visitTimes(a)).isEmpty();
    }

    private Annonce listing() {
        OrganizationSettings s =
                settings.findByOrgId(ORG)
                        .orElseGet(
                                () -> {
                                    OrganizationSettings n = new OrganizationSettings();
                                    n.setOrgId(ORG);
                                    return n;
                                });
        Map<String, Object> map = new HashMap<>();
        map.put(
                "visits",
                Map.of(
                        "enabled",
                        true,
                        "days",
                        List.of(1, 2, 3, 4, 5, 6),
                        "start",
                        "09:00",
                        "end",
                        "19:00",
                        "slotMinutes",
                        60,
                        "minNoticeHours",
                        1,
                        "horizonDays",
                        14));
        s.setSettings(map);
        settings.save(s);
        Annonce a =
                data.annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Iberia")
                        .withType(AnnonceType.SALE)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .withCity("Tanger")
                        .persist();
        fresh();
        return a;
    }

    private List<String> visitTimes(Annonce a) throws Exception {
        List<String> out = new ArrayList<>();
        JsonNode v =
                json(
                        mockMvc.perform(
                                        get(
                                                "/api/v1/portal/annonces/"
                                                        + a.getId()
                                                        + "/visit-slots"))
                                .andExpect(status().isOk()));
        for (JsonNode day : v.path("days")) {
            if (DAY.toString().equals(day.path("date").asText())) {
                day.path("times")
                        .forEach(t -> out.add(t.asText().replaceAll("^.*T", "").substring(0, 5)));
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ lecture

    @Test
    void participantReadsTitleAndNumber() throws Exception {
        long id = meeting(OMAR, TEN, SALMA);
        for (Who reader : new Who[] {OMAR, SALMA, NADIA, CHEF}) {
            JsonNode e = agenda(reader, SALMA).getFirst();
            assertThat(e.path("kind").asText()).isEqualTo("MEETING");
            assertThat(e.path("title").asText()).isEqualTo("Point secret");
            assertThat(e.path("meetingId").asLong()).isEqualTo(id);
            assertThat(e.path("startTime").asText()).isEqualTo(iso(TEN));
        }
    }

    @Test
    void strangerReadsBusyOnly() throws Exception {
        meeting(CHEF, TEN, SALMA);
        // Un manager n'ouvre pas une réunion de l'administrateur (D-MTG-09).
        for (Who reader : new Who[] {OMAR, NADIA}) {
            JsonNode e = agenda(reader, SALMA).getFirst();
            assertThat(e.path("kind").asText()).isEqualTo("BUSY");
            assertThat(e.fieldNames())
                    .toIterable()
                    .containsExactlyInAnyOrder(
                            "kind", "startTime", "endTime", "userId", "userName");
        }
    }

    @Test
    void declinedMeetingLeavesTheAgenda() throws Exception {
        long id = meeting(OMAR, TEN, SALMA);
        call(
                SALMA,
                put("/api/v1/meetings/" + id + "/reply")
                        .content(text(Map.of("reply", "DECLINED"))));
        assertThat(agenda(SALMA, SALMA)).isEmpty();
        assertThat(agenda(SALMA, OMAR).getFirst().path("title").asText()).isEqualTo("Point secret");
    }

    @Test
    void absenceHasNoReason() throws Exception {
        absent(OMAR);
        for (Who reader : new Who[] {OMAR, SALMA, CHEF}) {
            JsonNode e = agenda(reader, OMAR).getFirst();
            assertThat(e.path("kind").asText()).isEqualTo("ABSENCE");
            assertThat(e.path("startTime").asText()).isEqualTo(iso(DAY.atStartOfDay()));
            assertThat(e.path("endTime").asText()).isEqualTo(iso(DAY.plusDays(1).atStartOfDay()));
            assertThat(e.fieldNames())
                    .toIterable()
                    .containsExactlyInAnyOrder(
                            "kind", "startTime", "endTime", "userId", "userName");
        }
    }

    @Test
    void anotherAgencySeesAndBlocksNothing() throws Exception {
        meeting(OMAR, TEN, SALMA);
        absent(NADIA);
        assertThat(
                        json(
                                call(
                                        AILLEURS,
                                        get("/api/v1/agenda")
                                                .param("from", iso(DAY.atStartOfDay()))
                                                .param("to", iso(DAY.plusDays(1).atStartOfDay())))))
                .isEmpty();
    }

    @Test
    void moduleOffFreesEverything() throws Exception {
        meeting(OMAR, TEN, SALMA);
        absent(NADIA);
        states.moduleOff(ORG, Feature.MODULE_MEETING);
        try {
            assertThat(agenda(SALMA, SALMA)).isEmpty();
            assertThat(agenda(SALMA, NADIA)).isEmpty();
            appointment(SALMA, TEN).andExpect(status().isCreated());
            appointment(NADIA, TEN).andExpect(status().isCreated());
        } finally {
            states.moduleOn(ORG, Feature.MODULE_MEETING);
        }
    }

    /**
     * D-MTG-09 : déclarer l'absence d'un agent n'apprend rien d'une réunion de l'administrateur.
     */
    @Test
    void absenceForAnAgentHidesTheAdminsMeeting() throws Exception {
        meeting(CHEF, TEN, OMAR);
        long hers = meeting(NADIA, TEN.plusHours(2), OMAR);
        JsonNode met =
                json(call(
                                        NADIA,
                                        post("/api/v1/absences")
                                                .content(
                                                        text(
                                                                Map.of(
                                                                        "userId",
                                                                        OMAR.id(),
                                                                        "startDate",
                                                                        DAY,
                                                                        "endDate",
                                                                        DAY,
                                                                        "reason",
                                                                        "LEAVE"))))
                                .andExpect(status().isCreated()))
                        .path("meetings");
        assertThat(met).hasSize(2);
        assertThat(met.get(0).path("title").asText(null)).isNull();
        assertThat(met.get(0).path("id").asText(null)).isNull();
        assertThat(met.get(1).path("id").asLong()).isEqualTo(hers);
        assertThat(met.get(1).path("title").asText()).isEqualTo("Point secret");
    }

    @Test
    void personalSlotUnderAMeetingCanBeRenamedNotMoved() throws Exception {
        Map<String, Object> slot = new HashMap<>();
        slot.put("title", "Dentiste");
        slot.put("startTime", iso(TEN));
        slot.put("endTime", iso(TEN.plusHours(1)));
        long id =
                json(call(OMAR, post("/api/v1/agenda/blocks").content(text(slot)))
                                .andExpect(status().isCreated()))
                        .path("blockId")
                        .asLong();
        meeting(SALMA, TEN, OMAR);
        slot.put("title", "Dentiste, rue Allal");
        call(OMAR, put("/api/v1/agenda/blocks/" + id).content(text(slot)))
                .andExpect(status().isOk());
        slot.put("endTime", iso(TEN.plusMinutes(90)));
        taken(call(OMAR, put("/api/v1/agenda/blocks/" + id).content(text(slot))));
    }
}
