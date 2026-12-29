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
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** Compte rendu et actions vers Tâches (SF-32, UC-MTG5). Omar tient la réunion avec Salma. */
class MeetingReportBackendE2ETest extends MeetingTestBase {

    private static final LocalDateTime TEN = OpenSlot.in(3, 10);
    private static final LocalDate DUE = LocalDate.now().plusDays(4);

    private String text(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    private long meeting(Who host, Who... guests) throws Exception {
        Map<String, Object> in =
                Map.of(
                        "title", "Point secret",
                        "startTime", iso(TEN),
                        "endTime", iso(TEN.plusHours(1)),
                        "participants", Stream.of(guests).map(Who::id).toList(),
                        "agenda", List.of(Map.of("title", "Mandats")));
        return json(call(host, post("/api/v1/meetings").content(text(in)))
                        .andExpect(status().isCreated()))
                .path("meeting")
                .path("id")
                .asLong();
    }

    private void set(long id, String status) {
        jdbc.update(
                "UPDATE meeting SET status = ?, ended_at = CASE WHEN ? = 'ENDED' THEN"
                        + " CURRENT_TIMESTAMP ELSE NULL END WHERE id = ?",
                status,
                status,
                id);
    }

    private JsonNode view(Who who, long id) throws Exception {
        return json(call(who, get("/api/v1/meetings/" + id)).andExpect(status().isOk()));
    }

    private ResultActions decide(Who who, long id, String text) throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("text", text);
        return call(who, post("/api/v1/meetings/" + id + "/decisions").content(text(in)));
    }

    private ResultActions act(Who who, long id, String title, Who assignee, LocalDate due)
            throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("title", title);
        in.put("assigneeId", assignee == null ? null : assignee.id());
        in.put("dueDate", due == null ? null : due.toString());
        return call(who, post("/api/v1/meetings/" + id + "/actions").content(text(in)));
    }

    private ResultActions send(Who who, long id) throws Exception {
        return call(who, post("/api/v1/meetings/" + id + "/actions/tasks"));
    }

    private static void refused(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    // ------------------------------------------------------------------ qui note

    @Test
    void presentParticipantNotesWhileLive() throws Exception {
        long id = meeting(OMAR, SALMA, NADIA);
        set(id, "LIVE");
        refused(decide(SALMA, id, "Non"), 403, "MEETING_NOTE");
        jdbc.update(
                "UPDATE meeting_participant SET joined_at = CURRENT_TIMESTAMP WHERE meeting_id = ?"
                        + " AND user_id = ?",
                id,
                SALMA.id());
        decide(SALMA, id, "On garde le samedi").andExpect(status().isCreated());
        // Noter n'est pas envoyer.
        act(SALMA, id, "Rappeler", SALMA, DUE).andExpect(status().isCreated());
        refused(send(SALMA, id), 403, "MEETING_NOT_HOST");
        assertThat(view(NADIA, id).path("decisions")).hasSize(1);
    }

    @Test
    void onlyHostAndManagementNoteAfterwards() throws Exception {
        long id = meeting(OMAR, SALMA);
        for (String state : List.of("PLANNED", "ENDED")) {
            set(id, state);
            decide(OMAR, id, "Par l'hôte").andExpect(status().isCreated());
            decide(NADIA, id, "Par la direction").andExpect(status().isCreated());
            refused(decide(SALMA, id, "Par l'invitée"), 403, "MEETING_NOTE");
            assertThat(view(OMAR, id).path("canNote").asBoolean()).isTrue();
            assertThat(view(SALMA, id).path("canNote").asBoolean()).isFalse();
        }
        long hers = meeting(SALMA, NADIA);
        refused(decide(OMAR, hers, "Pas invité"), 404, "MEETING_NOT_FOUND");
        refused(decide(AILLEURS, id, "Autre agence"), 404, "MEETING_NOT_FOUND");
        // D-MTG-09 : invitée par l'administrateur, la manager lit sans corriger.
        long chef = meeting(CHEF, NADIA);
        set(chef, "ENDED");
        refused(decide(NADIA, chef, "Non"), 403, "MEETING_NOTE");
    }

    @Test
    void cancelledMeetingIsClosed() throws Exception {
        long id = meeting(OMAR, SALMA);
        act(OMAR, id, "Rappeler", SALMA, DUE).andExpect(status().isCreated());
        set(id, "CANCELLED");
        refused(decide(OMAR, id, "Trop tard"), 409, "MEETING_CLOSED");
        refused(send(OMAR, id), 409, "MEETING_CLOSED");
    }

    // ------------------------------------------------------------------ noter

    @Test
    void pointsAndDecisionsAreCorrected() throws Exception {
        long id = meeting(OMAR, SALMA);
        long other = meeting(NADIA, SALMA);
        set(id, "ENDED");
        long point = view(OMAR, id).path("agenda").get(0).path("id").asLong();
        String url = "/api/v1/meetings/" + id + "/agenda/" + point;
        call(OMAR, put(url).content("{\"done\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.done").value(true));
        assertThat(view(SALMA, id).path("agenda").get(0).path("done").asBoolean()).isTrue();
        call(OMAR, put(url).content("{\"done\":false}")).andExpect(jsonPath("$.done").value(false));
        // Un point d'une autre réunion ne se coche pas par celle-ci.
        call(
                        NADIA,
                        put("/api/v1/meetings/" + other + "/agenda/" + point)
                                .content("{\"done\":true}"))
                .andExpect(status().isNotFound());

        refused(decide(OMAR, id, "  "), 400, "MEETING_NOTE");
        refused(decide(OMAR, id, "x".repeat(501)), 400, "MEETING_NOTE");
        long d = json(decide(OMAR, id, " On garde le samedi ")).path("id").asLong();
        assertThat(view(OMAR, id).path("decisions").get(0).path("text").asText())
                .isEqualTo("On garde le samedi");
        call(NADIA, delete("/api/v1/meetings/" + other + "/decisions/" + d))
                .andExpect(status().isNotFound());
        call(OMAR, delete("/api/v1/meetings/" + id + "/decisions/" + d))
                .andExpect(status().isNoContent());
        assertThat(view(OMAR, id).path("decisions")).isEmpty();
    }

    @Test
    void actionNeedsAParticipantAndADueDate() throws Exception {
        long id = meeting(OMAR, SALMA);
        refused(act(OMAR, id, "", SALMA, DUE), 400, "MEETING_NOTE");
        refused(act(OMAR, id, "x".repeat(201), SALMA, DUE), 400, "MEETING_NOTE");
        refused(act(OMAR, id, "Rappeler", null, DUE), 400, "MEETING_NOTE");
        refused(act(OMAR, id, "Rappeler", NADIA, DUE), 400, "MEETING_NOTE");
        refused(act(OMAR, id, "Rappeler", SALMA, null), 400, "MEETING_NOTE");
        refused(
                act(OMAR, id, "Rappeler", SALMA, LocalDate.now().minusDays(1)),
                400,
                "MEETING_NOTE");
        act(OMAR, id, "Rappeler", SALMA, LocalDate.now())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeName").value("Nom mt-salma"))
                .andExpect(jsonPath("$.sent").value(false));
    }

    // ------------------------------------------------------------------ vers Tâches

    @Test
    void eachActionBecomesOneTask() throws Exception {
        long id = meeting(OMAR, SALMA);
        act(OMAR, id, "Rappeler les acheteurs", SALMA, DUE);
        act(OMAR, id, "Photos du riad", OMAR, DUE);
        send(OMAR, id).andExpect(status().isOk()).andExpect(jsonPath("$.created").value(2));
        send(OMAR, id).andExpect(jsonPath("$.created").value(0));
        act(OMAR, id, "Une de plus", SALMA, DUE);
        send(OMAR, id).andExpect(jsonPath("$.created").value(1));

        // Lues par toute l'agence : ni titre de la réunion, ni dossier.
        List<Map<String, Object>> tasks =
                jdbc.queryForList(
                        "SELECT title, description, dossier_id, due_date FROM task WHERE org_id = ?"
                                + " AND assigned_to = ? ORDER BY id",
                        ORG,
                        SALMA.id());
        assertThat(tasks).hasSize(2);
        assertThat(tasks.get(0).get("title")).isEqualTo("Rappeler les acheteurs");
        assertThat(tasks.get(0).get("dossier_id")).isNull();
        assertThat(tasks.get(0).get("description").toString())
                .contains("réunion d'équipe")
                .doesNotContain("secret");
        JsonNode seen =
                json(call(SALMA, get("/api/v1/tasks").param("assignedTo", SALMA.id())))
                        .path("content");
        assertThat(seen.get(0).path("dueDate").asText()).startsWith(DUE + "T18:00");
    }

    @Test
    void sentActionIsFrozenEvenWithoutItsTask() throws Exception {
        long id = meeting(OMAR, SALMA);
        long a = json(act(OMAR, id, "Rappeler", SALMA, DUE)).path("id").asLong();
        long free = json(act(OMAR, id, "Relire", SALMA, DUE)).path("id").asLong();
        call(OMAR, delete("/api/v1/meetings/" + id + "/actions/" + free))
                .andExpect(status().isNoContent());
        send(OMAR, id).andExpect(jsonPath("$.created").value(1));
        refused(
                call(OMAR, delete("/api/v1/meetings/" + id + "/actions/" + a)),
                409,
                "MEETING_ACTION_SENT");

        long task = view(OMAR, id).path("actions").get(0).path("taskId").asLong();
        call(CHEF, delete("/api/v1/tasks/" + task)).andExpect(status().is2xxSuccessful());
        JsonNode after = view(OMAR, id).path("actions").get(0);
        assertThat(after.path("sent").asBoolean()).isTrue();
        assertThat(after.path("taskId").isNull()).isTrue();
        send(OMAR, id).andExpect(jsonPath("$.created").value(0));
    }

    @Test
    void nothingIsSentToSomeoneWhoLeft() throws Exception {
        long id = meeting(OMAR, SALMA);
        act(OMAR, id, "Relire", SALMA, DUE).andExpect(status().isCreated());
        long a = json(act(OMAR, id, "Rappeler", SALMA, DUE)).path("id").asLong();
        jdbc.update("UPDATE meeting_action SET assignee_id = ? WHERE id = ?", PARTI.id(), a);
        em.clear();
        refused(send(OMAR, id), 409, "MEETING_ACTION_ASSIGNEE: « Rappeler »");
        assertThat(view(OMAR, id).path("actions").get(0).path("sent").asBoolean()).isFalse();
        // Retirée, elle ne bloque plus les autres.
        call(OMAR, delete("/api/v1/meetings/" + id + "/actions/" + a))
                .andExpect(status().isNoContent());
        send(OMAR, id).andExpect(jsonPath("$.created").value(1));
    }

    @Test
    void readOnlyAgencyWritesNothing() throws Exception {
        states.readOnly(ORG);
        decide(OMAR, 1, "Non").andExpect(status().isPaymentRequired());
    }

    @Test
    void moduleOffWritesNothing() throws Exception {
        states.moduleOff(ORG, Feature.MODULE_MEETING);
        try {
            refused(decide(OMAR, 1, "Non"), 403, "FEATURE_DISABLED");
        } finally {
            // L'état des modules est gardé en mémoire : il survivrait à l'annulation du test.
            states.moduleOn(ORG, Feature.MODULE_MEETING);
        }
    }
}
