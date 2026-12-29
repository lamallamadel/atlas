package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Dossier;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Réunions d'équipe (SF-32, UC-MTG2). */
class MeetingBackendE2ETest extends MeetingTestBase {

    private static final LocalDateTime TEN = OpenSlot.in(3, 10);

    @Autowired private MeetingRepository meetings;
    @Autowired private MeetingParticipantRepository participants;
    @Autowired private MeetingService service;
    @Autowired private MeetingJob job;

    // ------------------------------------------------------------------ outils

    private Map<String, Object> body(LocalDateTime start, Who... guests) {
        Map<String, Object> in = new HashMap<>();
        in.put("title", "Point du lundi");
        in.put("startTime", iso(start));
        in.put("endTime", iso(start.plusHours(1)));
        in.put("participants", Stream.of(guests).map(Who::id).toList());
        in.put("agenda", List.of(Map.of("title", "Chiffres"), Map.of("title", "Visites")));
        return in;
    }

    private String text(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    private ResultActions create(Who who, Map<String, Object> in) throws Exception {
        return call(who, post("/api/v1/meetings").content(text(in)));
    }

    private JsonNode created(Who who, Map<String, Object> in) throws Exception {
        return json(create(who, in).andExpect(status().isCreated()));
    }

    private static long id(JsonNode view) {
        return view.path("meeting").path("id").asLong();
    }

    private ResultActions read(Who who, long id) throws Exception {
        return call(who, get("/api/v1/meetings/" + id));
    }

    private ResultActions update(Who who, long id, Map<String, Object> in) throws Exception {
        return call(who, put("/api/v1/meetings/" + id).content(text(in)));
    }

    private ResultActions reply(Who who, long id, String reply) throws Exception {
        return call(
                who,
                put("/api/v1/meetings/" + id + "/reply").content(text(Map.of("reply", reply))));
    }

    private ResultActions act(Who who, long id, String action) throws Exception {
        return call(who, post("/api/v1/meetings/" + id + action));
    }

    private ResultActions join(Who who, String code) throws Exception {
        return call(who, post("/api/v1/meetings/join").content(text(Map.of("code", code))));
    }

    private String replyOf(long id, Who who) {
        return jdbc.queryForObject(
                "SELECT reply FROM meeting_participant WHERE meeting_id = ? AND user_id = ?",
                String.class,
                id,
                who.id());
    }

    private static ResultActions code(ResultActions r, int status, String code) throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    private void restrictToOwnDossiers() throws Exception {
        call(CHEF, put("/api/v1/team/settings").content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());
    }

    /** Réunion en cours depuis 20 minutes, prévue pour encore 10. */
    private LocalDateTime started(long id) {
        LocalDateTime start = LocalDateTime.now().minusMinutes(20).withNano(0);
        jdbc.update(
                "UPDATE meeting SET start_time = ?, end_time = ? WHERE id = ?",
                Timestamp.valueOf(start),
                Timestamp.valueOf(start.plusMinutes(30)),
                id);
        return start;
    }

    // ------------------------------------------------------------------ planifier

    @Test
    void hostIsAParticipantAndGuestsAreNotified() throws Exception {
        JsonNode v = created(OMAR, body(TEN, SALMA, NADIA));
        assertThat(v.path("participants")).hasSize(3);
        assertThat(v.path("meeting").path("hostName").asText()).isEqualTo("Nom mt-omar");
        assertThat(v.path("meeting").path("participantCount").asInt()).isEqualTo(3);
        assertThat(v.path("meeting").path("canEdit").asBoolean()).isTrue();
        assertThat(v.path("videoReady").asBoolean()).isFalse();
        assertThat(v.path("meeting").path("canEnter").asBoolean()).isFalse();
        assertThat(v.path("joinCode").asText()).matches("[2-9A-HJKLMNP-Z]{4}-[2-9A-HJKLMNP-Z]{4}");
        assertThat(v.toString()).doesNotContain("roomKey");
        assertThat(v.path("agenda").get(1).path("title").asText()).isEqualTo("Visites");
        assertThat(replyOf(id(v), OMAR)).isEqualTo("ACCEPTED");
        assertThat(replyOf(id(v), SALMA)).isEqualTo("PENDING");
        assertThat(notifications(OMAR)).isZero();
        assertThat(notifications(SALMA)).isEqualTo(1);
        assertThat(notifications(NADIA)).isEqualTo(1);
    }

    @Test
    void guestMustBeAnActiveMember() throws Exception {
        for (Who w : new Who[] {AILLEURS, PARTI, COMPTA}) {
            code(create(OMAR, body(TEN, SALMA, w)), 400, "MEETING_PARTICIPANTS");
        }
        code(create(OMAR, body(TEN)), 400, "MEETING_PARTICIPANTS");
        assertThat(meetings.count()).isZero();
        assertThat(notifications(SALMA)).isZero();
    }

    @Test
    void repeatedGuestCountsOnce() throws Exception {
        JsonNode v = created(OMAR, body(TEN, SALMA, SALMA, OMAR));
        assertThat(v.path("participants")).hasSize(2);
    }

    @Test
    void boundsAnswerTheirCode() throws Exception {
        Map<String, Object> in = body(TEN, SALMA);
        in.put("title", " ");
        code(create(OMAR, in), 400, "MEETING_TITLE");
        in = body(TEN, SALMA);
        in.put("endTime", iso(TEN.plusMinutes(5)));
        code(create(OMAR, in), 400, "MEETING_DURATION");
        code(create(OMAR, body(TEN.minusDays(30), SALMA)), 400, "MEETING_PAST");
        code(create(OMAR, body(TEN.plusMonths(4), SALMA)), 400, "MEETING_TOO_FAR");
        in = body(TEN, SALMA);
        in.put("agenda", List.of(Map.of("title", "x".repeat(201))));
        code(create(OMAR, in), 400, "MEETING_AGENDA");
    }

    @Test
    void availabilitySaysOnlyBusyOrAbsent() throws Exception {
        call(
                        SALMA,
                        post("/api/v1/agenda/blocks")
                                .content(
                                        text(
                                                Map.of(
                                                        "title", "Dentiste",
                                                        "startTime", iso(TEN),
                                                        "endTime", iso(TEN.plusHours(1))))))
                .andExpect(status().isCreated());
        call(
                        NADIA,
                        post("/api/v1/absences")
                                .content(
                                        text(
                                                Map.of(
                                                        "startDate", TEN.toLocalDate(),
                                                        "endDate", TEN.toLocalDate(),
                                                        "reason", "LEAVE"))))
                .andExpect(status().isCreated());

        JsonNode seen = availability(OMAR, null);
        Map<String, String> states = new HashMap<>();
        for (JsonNode line : seen) {
            assertThat(line.fieldNames()).toIterable().containsExactlyInAnyOrder("userId", "state");
            states.put(line.path("userId").asText(), line.path("state").asText());
        }
        assertThat(states)
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of(
                                OMAR.id(), "FREE",
                                SALMA.id(), "BUSY",
                                NADIA.id(), "ABSENT",
                                CHEF.id(), "FREE"));
        create(OMAR, body(TEN, SALMA, NADIA)).andExpect(status().isCreated());
    }

    private JsonNode availability(Who who, Long except) throws Exception {
        var r =
                get("/api/v1/meetings/availability")
                        .param("start", iso(TEN))
                        .param("end", iso(TEN.plusHours(1)));
        return json(
                call(who, except == null ? r : r.param("except", except.toString()))
                        .andExpect(status().isOk()));
    }

    @Test
    void anotherMeetingMakesBusyUnlessDeclinedOrTheSame() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        assertThat(availability(OMAR, null).toString())
                .contains("{\"userId\":\"mt-salma\",\"state\":\"BUSY\"}");
        assertThat(availability(OMAR, id).toString()).doesNotContain("BUSY");
        reply(SALMA, id, "DECLINED").andExpect(status().isOk());
        assertThat(availability(OMAR, null).toString())
                .contains("{\"userId\":\"mt-salma\",\"state\":\"FREE\"}");
    }

    // ------------------------------------------------------------------ modifier

    @Test
    void onlyHostOrManagementEdits() throws Exception {
        long id = id(created(OMAR, body(TEN, NADIA)));
        read(SALMA, id).andExpect(status().isNotFound());
        code(update(SALMA, id, body(TEN, NADIA)), 404, "MEETING_NOT_FOUND");
        update(OMAR, id, body(TEN, NADIA, SALMA)).andExpect(status().isOk());

        code(update(SALMA, id, body(TEN, NADIA)), 403, "MEETING_NOT_HOST");
        code(act(SALMA, id, "/cancel"), 403, "MEETING_NOT_HOST");
        code(act(SALMA, id, "/end"), 403, "MEETING_NOT_HOST");
        read(SALMA, id).andExpect(jsonPath("$.meeting.canEdit").value(false));
        // La direction lit et modifie sans être invitée ; l'hôte reste l'hôte.
        update(CHEF, id, body(TEN, SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.hostId").value(OMAR.id()))
                .andExpect(jsonPath("$.participants.length()").value(2));
    }

    @Test
    void newTimeResetsRepliesNewAgendaDoesNot() throws Exception {
        JsonNode v = created(OMAR, body(TEN, SALMA));
        long id = id(v);
        reply(SALMA, id, "ACCEPTED").andExpect(status().isOk());
        jdbc.update(
                "UPDATE meeting_agenda_item SET done = TRUE WHERE id = ?",
                v.path("agenda").get(1).path("id").asLong());

        Map<String, Object> in = body(TEN, SALMA);
        in.put(
                "agenda",
                List.of(
                        Map.of(
                                "id",
                                v.path("agenda").get(1).path("id").asLong(),
                                "title",
                                "Visites"),
                        Map.of("title", "Divers")));
        update(OMAR, id, in)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agenda.length()").value(2))
                .andExpect(jsonPath("$.agenda[0].title").value("Visites"))
                .andExpect(jsonPath("$.agenda[0].done").value(true))
                .andExpect(jsonPath("$.agenda[1].done").value(false));
        assertThat(replyOf(id, SALMA)).isEqualTo("ACCEPTED");
        assertThat(notifications(SALMA)).isEqualTo(1);

        update(OMAR, id, body(TEN.plusHours(2), SALMA)).andExpect(status().isOk());
        assertThat(replyOf(id, SALMA)).isEqualTo("PENDING");
        assertThat(replyOf(id, OMAR)).isEqualTo("ACCEPTED");
        assertThat(notifications(SALMA)).isEqualTo(2);
        assertThat(notifications(OMAR)).isZero();
    }

    @Test
    void removedGuestIsToldAndLosesTheMeeting() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA, NADIA)));
        update(OMAR, id, body(TEN, NADIA)).andExpect(status().isOk());
        assertThat(notifications(SALMA)).isEqualTo(2);
        assertThat(notifications(NADIA)).isEqualTo(1);
        read(SALMA, id).andExpect(status().isNotFound());
    }

    @Test
    void firstAcceptanceTellsNobody() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        reply(SALMA, id, "ACCEPTED").andExpect(status().isOk());
        assertThat(notifications(OMAR)).isZero();
    }

    @Test
    void acceptingOverAnotherCommitmentAsksFirst() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        reply(SALMA, id, "DECLINED").andExpect(status().isOk());
        call(
                        SALMA,
                        post("/api/v1/agenda/blocks")
                                .content(
                                        text(
                                                Map.of(
                                                        "title", "Dentiste",
                                                        "startTime", iso(TEN),
                                                        "endTime", iso(TEN.plusHours(1))))))
                .andExpect(status().isCreated());
        code(reply(SALMA, id, "ACCEPTED"), 409, "MEETING_SLOT_TAKEN");
        assertThat(replyOf(id, SALMA)).isEqualTo("DECLINED");
        assertThat(notifications(OMAR)).isEqualTo(1);
        call(
                        SALMA,
                        put("/api/v1/meetings/" + id + "/reply")
                                .content("{\"reply\":\"ACCEPTED\",\"confirmTaken\":true}"))
                .andExpect(status().isOk());
        assertThat(replyOf(id, SALMA)).isEqualTo("ACCEPTED");
    }

    @Test
    void acceptingDuringAnAbsenceAsksFirstAndDecliningNever() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        call(
                        SALMA,
                        post("/api/v1/absences")
                                .content(
                                        text(
                                                Map.of(
                                                        "startDate", TEN.toLocalDate(),
                                                        "endDate", TEN.toLocalDate(),
                                                        "reason", "LEAVE"))))
                .andExpect(status().isCreated());
        code(reply(SALMA, id, "ACCEPTED"), 409, "MEETING_SLOT_TAKEN");
        reply(SALMA, id, "DECLINED").andExpect(status().isOk());
    }

    @Test
    void guestDeclinesThenAccepts() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        reply(SALMA, id, "DECLINED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.myReply").value("DECLINED"));
        reply(SALMA, id, "DECLINED").andExpect(status().isOk());
        assertThat(notifications(OMAR)).isEqualTo(1);
        // L'hôte le croyait absent : il apprend son retour, une seule fois.
        reply(SALMA, id, "ACCEPTED").andExpect(status().isOk());
        reply(SALMA, id, "ACCEPTED").andExpect(status().isOk());
        assertThat(notifications(OMAR)).isEqualTo(2);
        code(reply(SALMA, id, "PENDING"), 400, "MEETING_REPLY");
        code(reply(OMAR, id, "DECLINED"), 400, "MEETING_REPLY");
        code(reply(CHEF, id, "DECLINED"), 403, "MEETING_NOT_INVITED");
        started(id);
        act(OMAR, id, "/end").andExpect(status().isOk());
        code(reply(SALMA, id, "DECLINED"), 409, "MEETING_CLOSED");
    }

    @Test
    void cancelledMeetingIsFrozen() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        act(OMAR, id, "/cancel")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.status").value("CANCELLED"));
        assertThat(notifications(SALMA)).isEqualTo(2);
        code(update(OMAR, id, body(TEN, SALMA)), 409, "MEETING_CLOSED");
        code(reply(SALMA, id, "ACCEPTED"), 409, "MEETING_CLOSED");
        code(act(OMAR, id, "/cancel"), 409, "MEETING_CLOSED");
        code(act(OMAR, id, "/end"), 409, "MEETING_CLOSED");
    }

    // ------------------------------------------------------------------ lister, rejoindre

    @Test
    void liveMeetingComesFirst() throws Exception {
        long later = id(created(OMAR, body(TEN.plusDays(1), SALMA)));
        long sooner = id(created(OMAR, body(TEN, SALMA)));
        long live = id(created(OMAR, body(TEN.plusDays(2), SALMA)));
        jdbc.update(
                "UPDATE meeting SET status = 'LIVE', started_at = CURRENT_TIMESTAMP WHERE id = ?",
                live);
        long old = id(created(OMAR, body(TEN, SALMA)));
        long older = id(created(OMAR, body(TEN.minusHours(1), SALMA)));
        jdbc.update(
                "UPDATE meeting SET status = 'ENDED', ended_at = CURRENT_TIMESTAMP WHERE id = ?",
                old);
        act(OMAR, older, "/cancel").andExpect(status().isOk());

        assertThat(ids(SALMA, "UPCOMING")).containsExactly(live, sooner, later);
        assertThat(ids(SALMA, "PAST")).containsExactly(old, older);
        assertThat(ids(CHEF, "UPCOMING")).hasSize(3);
        assertThat(ids(NADIA, "UPCOMING")).hasSize(3);
    }

    private List<Long> ids(Who who, String view) throws Exception {
        JsonNode page =
                json(
                        call(who, get("/api/v1/meetings").param("view", view).param("size", "500"))
                                .andExpect(status().isOk()));
        assertThat(page.path("videoReady").asBoolean()).isFalse();
        List<Long> out = new ArrayList<>();
        page.path("content").forEach(m -> out.add(m.path("id").asLong()));
        assertThat(page.path("totalElements").asInt()).isEqualTo(out.size());
        return out;
    }

    @Test
    void uninvitedAgentListsNothing() throws Exception {
        created(CHEF, body(TEN, NADIA));
        assertThat(ids(OMAR, "UPCOMING")).isEmpty();
    }

    @Test
    void managerDoesNotOpenTheAdminsMeeting() throws Exception {
        long secret = id(created(CHEF, body(TEN, OMAR)));
        long invited = id(created(CHEF, body(TEN.plusHours(2), NADIA)));
        long agents = id(created(OMAR, body(TEN.plusHours(4), SALMA)));

        assertThat(ids(NADIA, "UPCOMING")).containsExactly(invited, agents);
        code(read(NADIA, secret), 404, "MEETING_NOT_FOUND");
        code(act(NADIA, secret, "/cancel"), 404, "MEETING_NOT_FOUND");
        read(NADIA, invited)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.canEdit").value(false))
                .andExpect(jsonPath("$.canNote").value(false));
        code(act(NADIA, invited, "/cancel"), 403, "MEETING_NOT_HOST: seul l'administrateur");
        read(NADIA, agents).andExpect(jsonPath("$.meeting.canEdit").value(true));
        assertThat(ids(CHEF, "UPCOMING")).hasSize(3);

        act(CHEF, secret, "/cancel").andExpect(status().isOk());
        assertThat(ids(NADIA, "PAST")).isEmpty();
    }

    @Test
    void codeWorksForGuestsOnlyAndIsRateLimited() throws Exception {
        JsonNode v = created(NADIA, body(TEN, SALMA));
        String code = v.path("joinCode").asText();
        join(SALMA, " " + code.toLowerCase().replace("-", " "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id(v)));

        JsonNode notInvited = json(code(join(OMAR, code), 404, "MEETING_CODE_UNKNOWN"));
        JsonNode wrong = json(code(join(OMAR, "ZZZZ-ZZZZ"), 404, "MEETING_CODE_UNKNOWN"));
        assertThat(notInvited.path("detail")).isEqualTo(wrong.path("detail"));
        for (int i = 0; i < 8; i++) {
            join(OMAR, "ZZZZ-ZZZ" + (i + 2)).andExpect(status().isNotFound());
        }
        code(join(OMAR, code), 429, "MEETING_CODE_TRIES");
        // Le compte est par membre.
        join(SALMA, code).andExpect(status().isOk());
    }

    @Test
    void instantMeetingInvitesActiveTeam() throws Exception {
        JsonNode v =
                json(call(SALMA, post("/api/v1/meetings/instant")).andExpect(status().isCreated()));
        LocalDateTime start = LocalDateTime.parse(v.path("meeting").path("startTime").asText());
        LocalDateTime end = LocalDateTime.parse(v.path("meeting").path("endTime").asText());
        assertThat(Duration.between(start, LocalDateTime.now()).abs())
                .isLessThan(Duration.ofMinutes(1));
        assertThat(Duration.between(start, end)).isEqualTo(Duration.ofMinutes(30));
        List<String> invited = new ArrayList<>();
        v.path("participants").forEach(p -> invited.add(p.path("userId").asText()));
        assertThat(invited).containsExactlyInAnyOrder(OMAR.id(), SALMA.id(), NADIA.id(), CHEF.id());
        // Déjà prévenus : pas de rappel « commence bientôt » juste après.
        job.tick(LocalDateTime.now());
        fresh();
        assertThat(notifications(OMAR)).isEqualTo(1);
        assertThat(notifications(SALMA)).isZero();
    }

    // ------------------------------------------------------------------ élément lié

    @Test
    void archivedOrForbiddenLinkKeepsMeetingReadable() throws Exception {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Client Lié").persist();
        d.setAssignedTo(OMAR.id());
        fresh();
        Map<String, Object> in = body(TEN, SALMA);
        in.put("linkedKind", "DOSSIER");
        in.put("linkedId", d.getId());
        long id = id(created(OMAR, in));
        read(SALMA, id).andExpect(jsonPath("$.link.title").value("Client Lié"));

        restrictToOwnDossiers();
        read(OMAR, id).andExpect(jsonPath("$.link.title").value("Client Lié"));
        read(SALMA, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.kind").value("DOSSIER"))
                .andExpect(jsonPath("$.link.title").doesNotExist());
        // Relier un dossier qu'on ne lit pas : refusé.
        Map<String, Object> hers = body(TEN, OMAR);
        hers.put("linkedKind", "DOSSIER");
        hers.put("linkedId", d.getId());
        code(create(SALMA, hers), 400, "MEETING_LINK");

        jdbc.update("UPDATE dossier SET archived_at = CURRENT_TIMESTAMP WHERE id = ?", d.getId());
        read(OMAR, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.title").doesNotExist());
        // Modifier autre chose garde le lien tel quel.
        update(OMAR, id, in).andExpect(status().isOk());
    }

    @Test
    void linkIsWholeKnownAndFromTheAgency() throws Exception {
        long elsewhere =
                data.dossierBuilder().withOrgId(OTHER_ORG).withLeadName("Autre").persist().getId();
        for (Object[] link :
                new Object[][] {
                    {"DOSSIER", elsewhere}, {"ANNONCE", 999999L}, {"CONTACT", 1L}, {"DOSSIER", null}
                }) {
            Map<String, Object> in = body(TEN, SALMA);
            in.put("linkedKind", link[0]);
            in.put("linkedId", link[1]);
            code(create(OMAR, in), 400, "MEETING_LINK");
        }
        var annonce = data.annonceBuilder().withOrgId(ORG).withTitle("Villa Anfa").persist();
        fresh();
        Map<String, Object> in = body(TEN, SALMA);
        in.put("linkedKind", "ANNONCE");
        in.put("linkedId", annonce.getId());
        assertThat(created(OMAR, in).path("link").path("title").asText()).isEqualTo("Villa Anfa");
    }

    @Test
    void formerMemberStaysNamedAsFormer() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        MeetingParticipant gone = new MeetingParticipant();
        gone.setOrgId(ORG);
        gone.setMeetingId(id);
        gone.setUserId(PARTI.id());
        participants.saveAndFlush(gone);

        read(OMAR, id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants[2].name").value("Ancien membre"));
        // Sa présence n'empêche pas de modifier la réunion.
        update(OMAR, id, body(TEN, SALMA, PARTI))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants.length()").value(3));
    }

    // ------------------------------------------------------------------ rappel et fin

    @Test
    void jobRemindsOnceAndEndsUnattendedMeeting() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA, NADIA)));
        reply(NADIA, id, "DECLINED").andExpect(status().isOk());
        long omar = notifications(OMAR);

        job.tick(TEN.minusMinutes(11));
        fresh();
        assertThat(notifications(SALMA)).isEqualTo(1);
        job.tick(TEN.minusMinutes(10));
        job.tick(TEN.minusMinutes(9));
        fresh();
        assertThat(notifications(SALMA)).isEqualTo(2);
        assertThat(notifications(OMAR)).isEqualTo(omar + 1);
        assertThat(notifications(NADIA)).isEqualTo(1);

        job.tick(TEN.plusMinutes(59));
        fresh();
        assertThat(meetings.findById(id).orElseThrow().getStatus())
                .isEqualTo(MeetingStatus.PLANNED);
        job.tick(TEN.plusMinutes(61));
        fresh();
        Meeting m = meetings.findById(id).orElseThrow();
        assertThat(m.getStatus()).isEqualTo(MeetingStatus.ENDED);
        assertThat(m.getEndedAt()).isNotNull();
        assertThat(participants.findByMeetingIdOrderById(id))
                .allSatisfy(p -> assertThat(p.getAttendance()).isNull());
        assertThat(notifications(SALMA)).isEqualTo(2);
    }

    @Test
    void newTimeBringsANewReminder() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        job.tick(TEN.minusMinutes(10));
        fresh();
        update(OMAR, id, body(TEN.plusHours(3), SALMA)).andExpect(status().isOk());
        long before = notifications(SALMA);
        job.tick(TEN.plusHours(3).minusMinutes(10));
        fresh();
        assertThat(notifications(SALMA)).isEqualTo(before + 1);
    }

    @Test
    void jobLeavesALiveMeetingAlone() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        jdbc.update(
                "UPDATE meeting SET status = 'LIVE', started_at = CURRENT_TIMESTAMP WHERE id = ?",
                id);
        job.tick(TEN.plusHours(2));
        fresh();
        assertThat(meetings.findById(id).orElseThrow().getStatus()).isEqualTo(MeetingStatus.LIVE);
    }

    /** Sans serveur de visio, rien ne change et rien n'est accepté. */
    @Test
    void withoutVideoServerTheRoomStaysClosed() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        started(id);
        call(OMAR, post("/api/v1/meetings/" + id + "/room"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("VIDEO_UNAVAILABLE")));
        assertThat(meetings.findById(id).orElseThrow().getStatus())
                .isEqualTo(MeetingStatus.PLANNED);
        mockMvc.perform(post("/api/v1/webhooks/livekit").content("{}"))
                .andExpect(status().isServiceUnavailable());
    }

    /** Commencée : on la prolonge ou on la termine (cycle de vie, SF-32 § 6). */
    @Test
    void aLiveMeetingIsNeitherMovedNorCancelled() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        jdbc.update("UPDATE meeting SET status = 'LIVE' WHERE id = ?", id);
        em.clear();
        update(OMAR, id, body(TEN.plusHours(3), SALMA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("MEETING_STARTED")));
        call(OMAR, post("/api/v1/meetings/" + id + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("MEETING_STARTED")));
        // Le début n'est pas encore passé : on est entré en avance.
        Map<String, Object> longer = body(TEN, SALMA);
        longer.put("endTime", iso(TEN.plusHours(2)));
        update(OMAR, id, longer).andExpect(status().isOk());
        assertThat(replyOf(id, SALMA)).isEqualTo("PENDING");
        assertThat(meetings.findById(id).orElseThrow().getEndTime()).isEqualTo(TEN.plusHours(2));
    }

    @Test
    void concurrentEndHasOneEffect() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        Meeting seenTwice = meetings.findById(id).orElseThrow();
        assertThat(service.end(seenTwice)).isTrue();
        assertThat(service.end(seenTwice)).isFalse();
    }

    @Test
    void attendanceComesFromTheRoomWhenSomeoneEntered() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA, NADIA, CHEF)));
        reply(SALMA, id, "DECLINED").andExpect(status().isOk());
        call(
                        NADIA,
                        post("/api/v1/absences")
                                .content(
                                        text(
                                                Map.of(
                                                        "startDate", TEN.toLocalDate(),
                                                        "endDate", TEN.toLocalDate(),
                                                        "reason", "LEAVE"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meetings[0].title").value("Point du lundi"));
        jdbc.update(
                "UPDATE meeting_participant SET joined_at = CURRENT_TIMESTAMP WHERE meeting_id = ?"
                        + " AND user_id = ?",
                id,
                OMAR.id());
        jdbc.update(
                "UPDATE meeting SET status = 'LIVE', started_at = CURRENT_TIMESTAMP WHERE id = ?",
                id);
        act(OMAR, id, "/end")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participants[0].attendance").value("PRESENT"))
                .andExpect(jsonPath("$.participants[1].attendance").value("EXCUSED"))
                .andExpect(jsonPath("$.participants[2].attendance").value("EXCUSED"))
                .andExpect(jsonPath("$.participants[3].attendance").value("ABSENT"));
    }

    @Test
    void plannedMeetingEndsOnlyOnceStarted() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        code(act(OMAR, id, "/end"), 409, "MEETING_NOT_STARTED");
        read(SALMA, id).andExpect(jsonPath("$.meeting.status").value("PLANNED"));
        started(id);
        act(OMAR, id, "/end")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.status").value("ENDED"));
    }

    @Test
    void meetingUnderWayCanBeExtended() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        reply(SALMA, id, "ACCEPTED").andExpect(status().isOk());
        LocalDateTime start = started(id);
        Map<String, Object> in = body(start, SALMA);
        in.put("endTime", iso(start.plusMinutes(15)));
        code(update(OMAR, id, in), 400, "MEETING_PAST");

        update(OMAR, id, body(start, SALMA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meeting.endTime").value(iso(start.plusHours(1))));
        assertThat(replyOf(id, SALMA)).isEqualTo("ACCEPTED");
        assertThat(lastMessage(SALMA)).contains("se termine maintenant à");
    }

    @Test
    void instantMeetingOfALargeTeamSaysWhatToDo() throws Exception {
        List<Who> large = new ArrayList<>();
        large.add(new Who("ORG-MEETING-L", "mt-large-0", "ADMIN"));
        for (int i = 1; i < 31; i++) {
            large.add(new Who("ORG-MEETING-L", "mt-large-" + i, "AGENT"));
        }
        states.agency("ORG-MEETING-L");
        directory("ORG-MEETING-L", large.toArray(Who[]::new));
        code(call(large.get(0), post("/api/v1/meetings/instant")), 400, "MEETING_TEAM_TOO_LARGE");
    }

    @Test
    void reminderFollowsThePostponedTimeAndIsNeverLate() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        // Reportée pendant que le rappel attendait son tour.
        service.remind(id, ORG, TEN.minusDays(1));
        fresh();
        assertThat(notifications(SALMA)).isEqualTo(1);
        // Atlas était arrêté au moment du rappel : ne pas annoncer une réunion déjà commencée.
        job.tick(TEN.plusMinutes(30));
        fresh();
        assertThat(notifications(SALMA)).isEqualTo(1);
    }

    @Test
    void hostIsNotAskedToAnswerWhenManagementMovesIt() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        update(NADIA, id, body(TEN.plusHours(2), SALMA)).andExpect(status().isOk());
        assertThat(lastMessage(SALMA)).contains("Répondez de nouveau");
        assertThat(lastMessage(OMAR)).contains("a maintenant lieu").doesNotContain("Répondez");
    }

    private String lastMessage(Who who) {
        return jdbc.queryForList(
                        "SELECT message FROM notification WHERE org_id = ? AND recipient = ?"
                                + " ORDER BY id DESC",
                        String.class,
                        who.org(),
                        who.id())
                .get(0);
    }

    // ------------------------------------------------------------------ cloisonnement

    @Test
    void otherAgencySeesNothing() throws Exception {
        JsonNode v = created(OMAR, body(TEN, SALMA));
        long id = id(v);
        code(read(AILLEURS, id), 404, "MEETING_NOT_FOUND");
        code(update(AILLEURS, id, body(TEN, AILLEURS)), 404, "MEETING_NOT_FOUND");
        code(reply(AILLEURS, id, "ACCEPTED"), 404, "MEETING_NOT_FOUND");
        code(act(AILLEURS, id, "/cancel"), 404, "MEETING_NOT_FOUND");
        code(act(AILLEURS, id, "/end"), 404, "MEETING_NOT_FOUND");
        code(join(AILLEURS, v.path("joinCode").asText()), 404, "MEETING_CODE_UNKNOWN");
        assertThat(ids(AILLEURS, "UPCOMING")).isEmpty();
        assertThat(availability(AILLEURS, null).toString()).doesNotContain("mt-omar");
    }

    @Test
    void accountantOwnerAndPlatformAreRefused() throws Exception {
        long id = id(created(OMAR, body(TEN, SALMA)));
        for (Who w :
                new Who[] {
                    COMPTA, new Who("mt-owner", "OWNER"), new Who("mt-atlas", "SUPER_ADMIN")
                }) {
            read(w, id).andExpect(status().isForbidden());
            create(w, body(TEN, SALMA)).andExpect(status().isForbidden());
            call(w, get("/api/v1/meetings")).andExpect(status().isForbidden());
        }
    }

    @Test
    void moduleOffAnswers403() throws Exception {
        states.moduleOff(ORG, Feature.MODULE_MEETING);
        try {
            code(call(OMAR, get("/api/v1/meetings")), 403, "FEATURE_DISABLED");
            code(create(OMAR, body(TEN, SALMA)), 403, "FEATURE_DISABLED");
        } finally {
            states.moduleOn(ORG, Feature.MODULE_MEETING);
        }
    }
}
