package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.meetings.video.FakeLiveKitServer;
import com.example.backend.meetings.video.LiveKitSettings;
import com.example.backend.meetings.video.LiveKitTokens;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;

/** Entrée dans la salle, messages de LiveKit et présences (SF-32, lot 3), avec un faux serveur. */
class MeetingRoomBackendE2ETest extends MeetingTestBase {

    private static final FakeLiveKitServer VIDEO = new FakeLiveKitServer();
    private static final LocalDateTime TEN = OpenSlot.in(3, 10);

    @DynamicPropertySource
    static void video(DynamicPropertyRegistry r) {
        r.add("atlas.video.url", VIDEO::url);
        r.add("atlas.video.api-key", () -> FakeLiveKitServer.KEY);
        r.add("atlas.video.api-secret", () -> FakeLiveKitServer.SECRET);
        r.add("atlas.meetings.video-cron", () -> "-");
    }

    @Autowired private MeetingRepository meetings;
    @Autowired private MeetingParticipantRepository participants;
    @Autowired private MeetingRoomService rooms;
    @Autowired private MeetingAccess access;
    @Autowired private MeetingService service;
    @Autowired private LiveKitTokens tokens;
    @Autowired private LiveKitSettings settings;
    @Autowired private PlatformTransactionManager txm;

    @BeforeEach
    void emptyServer() {
        VIDEO.reset();
    }

    @AfterAll
    static void stop() {
        VIDEO.close();
    }

    private String text(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    /** Réunion d'Omar avec Salma et Nadia, qui commence dans tant de secondes. */
    private long meeting(long startsIn) throws Exception {
        return meeting(startsIn, SALMA, NADIA);
    }

    private long meeting(long startsIn, Who... guests) throws Exception {
        Map<String, Object> in =
                Map.of(
                        "title", "Point",
                        "startTime", iso(TEN),
                        "endTime", iso(TEN.plusHours(1)),
                        "participants", Stream.of(guests).map(Who::id).toList(),
                        "agenda", List.of());
        long id =
                json(call(OMAR, post("/api/v1/meetings").content(text(in)))
                                .andExpect(status().isCreated()))
                        .path("meeting")
                        .path("id")
                        .asLong();
        LocalDateTime start = LocalDateTime.now().withNano(0).plusSeconds(startsIn);
        jdbc.update(
                "UPDATE meeting SET start_time = ?, end_time = ? WHERE id = ?",
                Timestamp.valueOf(start),
                Timestamp.valueOf(start.plusHours(1)),
                id);
        em.clear();
        return id;
    }

    private ResultActions enter(Who who, long id) throws Exception {
        return call(who, post("/api/v1/meetings/" + id + "/room"));
    }

    private Meeting read(long id) {
        fresh();
        return meetings.findById(id).orElseThrow();
    }

    private MeetingParticipant person(long id, Who who) {
        fresh();
        return participants.findByMeetingIdAndUserId(id, who.id()).orElseThrow();
    }

    private static void refused(ResultActions r, int status, String code) throws Exception {
        r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    /** Message signé, comme LiveKit l'envoie ; l'heure est en secondes, en texte. */
    private ResultActions event(String event, String room, String identity, LocalDateTime at)
            throws Exception {
        String who = identity == null ? "" : ",\"participant\":{\"identity\":\"" + identity + "\"}";
        String body =
                "{\"event\":\"%s\",\"room\":{\"name\":\"%s\"}%s,\"createdAt\":\"%d\",\"inconnu\":1}"
                        .formatted(
                                event,
                                room,
                                who,
                                at.atZone(ZoneId.systemDefault()).toEpochSecond());
        byte[] raw = body.getBytes(StandardCharsets.UTF_8);
        ResultActions out =
                mockMvc.perform(
                        post("/api/v1/webhooks/livekit")
                                .contentType("application/webhook+json")
                                .header(
                                        "Authorization",
                                        FakeLiveKitServer.signature(
                                                raw,
                                                FakeLiveKitServer.KEY,
                                                FakeLiveKitServer.SECRET,
                                                300))
                                .content(raw));
        fresh();
        return out;
    }

    /** La personne entre dans la salle, et LiveKit le dit. */
    private void joins(long id, Who who, LocalDateTime at) throws Exception {
        String room = read(id).getRoomKey();
        String identity = "p" + person(id, who).getId();
        VIDEO.enter(room, identity);
        event("participant_joined", room, identity, at).andExpect(status().isOk());
    }

    private void leaves(long id, Who who, LocalDateTime at) throws Exception {
        String room = read(id).getRoomKey();
        String identity = "p" + person(id, who).getId();
        VIDEO.rooms.get(room).remove(identity);
        event("participant_left", room, identity, at).andExpect(status().isOk());
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    // ------------------------------------------------------------------ entrer

    @Test
    void aGuestEntersWithAPersonalToken() throws Exception {
        long id = meeting(300);
        JsonNode in = json(enter(SALMA, id).andExpect(status().isOk()));
        assertThat(in.path("url").asText()).isEqualTo(VIDEO.url());
        var claims = FakeLiveKitServer.read(in.path("token").asText());
        assertThat(claims.getSubject()).isEqualTo("p" + person(id, SALMA).getId());
        assertThat(claims.get("video", Map.class).get("room")).isEqualTo(read(id).getRoomKey());
        assertThat(VIDEO.rooms).containsOnlyKeys(read(id).getRoomKey());
        assertThat(in.path("participants")).hasSize(3);
        assertThat(in.path("participants").get(0).path("name").asText()).isEqualTo("Nom mt-omar");
        assertThat(in.path("participants").toString()).doesNotContain("\"mt-");
        // Demander l'accès n'est pas entrer.
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
        assertThat(person(id, SALMA).getJoinedAt()).isNull();
    }

    @Test
    void onlyGuestsEnterEvenAdmins() throws Exception {
        long id = meeting(0, SALMA);
        refused(enter(CHEF, id), 403, "MEETING_NOT_INVITED");
        refused(enter(NADIA, id), 403, "MEETING_NOT_INVITED");
        refused(enter(AILLEURS, id), 404, "MEETING_NOT_FOUND");
        enter(COMPTA, id).andExpect(status().isForbidden());
        assertThat(VIDEO.calls).isEmpty();
    }

    @Test
    void declinedGuestWhoEntersBecomesAccepted() throws Exception {
        long id = meeting(0);
        call(SALMA, put("/api/v1/meetings/" + id + "/reply").content("{\"reply\":\"DECLINED\"}"))
                .andExpect(status().isOk());
        enter(SALMA, id).andExpect(status().isOk());
        assertThat(person(id, SALMA).getReply()).isEqualTo(MeetingReply.ACCEPTED);
    }

    @Test
    void roomOpensTenMinutesBefore() throws Exception {
        long early = meeting(11 * 60);
        refused(enter(OMAR, early), 409, "MEETING_ROOM_CLOSED");
        enter(OMAR, meeting(10 * 60 - 5)).andExpect(status().isOk());
        // Heure passée sans que personne soit entré : le travail de fond va la clore.
        long over = meeting(-3700);
        refused(enter(OMAR, over), 409, "MEETING_ROOM_CLOSED");
        call(OMAR, get("/api/v1/meetings/" + over))
                .andExpect(jsonPath("$.meeting.canEnter").value(false));
        for (String state : List.of("ENDED", "CANCELLED")) {
            long id = meeting(0);
            jdbc.update(
                    "UPDATE meeting SET status = ?, ended_at = CASE WHEN ? = 'ENDED' THEN"
                            + " CURRENT_TIMESTAMP ELSE NULL END WHERE id = ?",
                    state,
                    state,
                    id);
            em.clear();
            refused(enter(OMAR, id), 409, "MEETING_ROOM_CLOSED");
        }
    }

    /** En cours au-delà de l'heure prévue : on peut y revenir après une coupure. */
    @Test
    void aLateMeetingCanBeReentered() throws Exception {
        long id = meeting(-3700);
        joins(id, OMAR, now());
        enter(SALMA, id).andExpect(status().isOk());
    }

    @Test
    void outageAnswers503AndChangesNothing() throws Exception {
        long id = meeting(0);
        call(SALMA, put("/api/v1/meetings/" + id + "/reply").content("{\"reply\":\"DECLINED\"}"));
        VIDEO.down = true;
        refused(enter(SALMA, id), 503, "VIDEO_UNAVAILABLE");
        assertThat(person(id, SALMA).getReply()).isEqualTo(MeetingReply.DECLINED);
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
    }

    @Test
    void aReadOnlyAgencyDoesNotEnter() throws Exception {
        long id = meeting(0);
        states.readOnly(ORG);
        enter(OMAR, id).andExpect(status().isPaymentRequired());
    }

    // ------------------------------------------------------------------ messages de LiveKit

    @Test
    void unsignedWebhookChangesNothing() throws Exception {
        long id = meeting(0);
        String body =
                "{\"event\":\"participant_joined\",\"room\":{\"name\":\"%s\"},\"participant\":{\"identity\":\"p%d\"},\"createdAt\":\"1\"}"
                        .formatted(read(id).getRoomKey(), person(id, SALMA).getId());
        mockMvc.perform(post("/api/v1/webhooks/livekit").content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(
                        post("/api/v1/webhooks/livekit")
                                .header(
                                        "Authorization",
                                        FakeLiveKitServer.signature(
                                                "{}".getBytes(StandardCharsets.UTF_8),
                                                FakeLiveKitServer.KEY,
                                                FakeLiveKitServer.SECRET,
                                                300))
                                .content(body))
                .andExpect(status().isUnauthorized());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
    }

    @Test
    void joinMakesMeetingLive() throws Exception {
        long id = meeting(300);
        LocalDateTime at = now();
        joins(id, SALMA, at);
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        assertThat(read(id).getStartedAt()).isEqualTo(at);
        assertThat(person(id, SALMA).getJoinedAt()).isEqualTo(at);
        // Présente, elle note ; un invité jamais entré ne note pas (CA-MTG-024).
        String note = text(Map.of("text", "Décidé"));
        call(SALMA, post("/api/v1/meetings/" + id + "/decisions").content(note))
                .andExpect(status().isCreated());
        long other = meeting(0, SALMA);
        joins(other, OMAR, at);
        refused(
                call(SALMA, post("/api/v1/meetings/" + other + "/decisions").content(note)),
                403,
                "MEETING_NOTE");
    }

    @Test
    void duplicateAndLateEventsAreHarmless() throws Exception {
        long id = meeting(-600);
        LocalDateTime t = now().minusMinutes(9);
        String room = read(id).getRoomKey();
        String salma = "p" + person(id, SALMA).getId();
        // Sortie reçue avant l'entrée.
        VIDEO.enter(room, "p" + person(id, OMAR).getId());
        event("participant_left", room, salma, t.plusMinutes(1)).andExpect(status().isOk());
        event("participant_joined", room, salma, t).andExpect(status().isOk());
        event("participant_joined", room, salma, t).andExpect(status().isOk());
        assertThat(person(id, SALMA).getJoinedAt()).isEqualTo(t);
        assertThat(person(id, SALMA).getLeftAt()).isEqualTo(t.plusMinutes(1));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        // Elle revient : présente, première entrée gardée.
        joins(id, SALMA, t.plusMinutes(2));
        assertThat(person(id, SALMA).getLeftAt()).isNull();
        assertThat(person(id, SALMA).getJoinedAt()).isEqualTo(t);
        // Deuxième onglet : LiveKit annonce le départ du premier alors qu'elle est là.
        event("participant_left", room, salma, t.plusMinutes(3)).andExpect(status().isOk());
        assertThat(person(id, SALMA).getLeftAt()).isNull();
        // Fin d'une salle rouverte depuis.
        event("room_finished", room, null, now()).andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);

        call(OMAR, post("/api/v1/meetings/" + id + "/end")).andExpect(status().isOk());
        event("participant_joined", room, "p" + person(id, NADIA).getId(), now())
                .andExpect(status().isOk());
        assertThat(person(id, NADIA).getJoinedAt()).isNull();
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.ENDED);
    }

    @Test
    void roomFinishedEndsMeetingAndSetsAttendance() throws Exception {
        long id = meeting(-3000, SALMA, NADIA, CHEF);
        call(SALMA, put("/api/v1/meetings/" + id + "/reply").content("{\"reply\":\"DECLINED\"}"));
        String today = LocalDate.now().toString();
        call(
                        CHEF,
                        post("/api/v1/absences")
                                .content(
                                        text(
                                                Map.of(
                                                        "userId",
                                                        NADIA.id(),
                                                        "startDate",
                                                        read(id).getStartTime()
                                                                .toLocalDate()
                                                                .toString(),
                                                        "endDate",
                                                        today,
                                                        "reason",
                                                        "LEAVE"))))
                .andExpect(status().isCreated());
        joins(id, OMAR, now().minusMinutes(40));
        leaves(id, OMAR, now().minusMinutes(20));
        String room = read(id).getRoomKey();
        VIDEO.rooms.remove(room);
        event("room_finished", room, null, now()).andExpect(status().isOk());
        event("room_finished", room, null, now()).andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.ENDED);
        assertThat(read(id).getEndedAt()).isNotNull();
        assertThat(person(id, OMAR).getAttendance()).isEqualTo(MeetingAttendance.PRESENT);
        assertThat(person(id, SALMA).getAttendance()).isEqualTo(MeetingAttendance.EXCUSED);
        assertThat(person(id, NADIA).getAttendance()).isEqualTo(MeetingAttendance.EXCUSED);
        assertThat(person(id, CHEF).getAttendance()).isEqualTo(MeetingAttendance.ABSENT);
    }

    /** Un essai de micro avant l'heure ne doit pas fermer la réunion aux autres. */
    @Test
    void aRoomEmptiedBeforeTheStartDoesNotEndTheMeeting() throws Exception {
        long id = meeting(0);
        joins(id, OMAR, now().minusMinutes(10));
        leaves(id, OMAR, now().minusMinutes(9));
        String room = read(id).getRoomKey();
        VIDEO.rooms.clear();
        event("room_finished", room, null, now()).andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        enter(SALMA, id).andExpect(status().isOk());
    }

    @Test
    void webhookFindsAgencyByRoomOnly() throws Exception {
        long id = meeting(0);
        event("participant_joined", "salle-inconnue", "p" + person(id, SALMA).getId(), now())
                .andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
        // Participant d'une autre réunion : rien n'est noté, il est sorti de la salle.
        long other = meeting(0);
        String room = read(id).getRoomKey();
        String stranger = "p" + person(other, SALMA).getId();
        VIDEO.enter(room, stranger);
        event("participant_joined", room, stranger, now()).andExpect(status().isOk());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
        assertThat(person(other, SALMA).getJoinedAt()).isNull();
        assertThat(VIDEO.rooms.get(room)).isEmpty();
    }

    // ------------------------------------------------------------------ messages perdus

    @Test
    void lostWebhookIsRecovered() throws Exception {
        long id = meeting(-3000);
        joins(id, OMAR, now().minusMinutes(40));
        String room = read(id).getRoomKey();
        LocalDateTime t = now();
        rooms.sweep(t);
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);

        // Le serveur a redémarré : la salle manque, puis revient.
        VIDEO.rooms.clear();
        rooms.sweep(t.plusMinutes(5));
        VIDEO.enter(room, "p" + person(id, OMAR).getId());
        rooms.sweep(t.plusMinutes(10));
        VIDEO.rooms.clear();
        rooms.sweep(t.plusMinutes(15));
        rooms.sweep(t.plusMinutes(20));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        VIDEO.down = true;
        rooms.sweep(t.plusMinutes(24));
        VIDEO.down = false;
        rooms.sweep(t.plusMinutes(25));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.ENDED);
        assertThat(person(id, OMAR).getAttendance()).isEqualTo(MeetingAttendance.PRESENT);
    }

    @Test
    void lostEntryIsRecovered() throws Exception {
        long id = meeting(-600);
        String room = read(id).getRoomKey();
        VIDEO.enter(room, "p" + person(id, SALMA).getId());
        LocalDateTime t = now();
        rooms.sweep(t);
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        assertThat(person(id, SALMA).getJoinedAt()).isEqualTo(t);
        assertThat(person(id, OMAR).getJoinedAt()).isNull();
    }

    /** Une rentrée ou une sortie perdue se répare aussi, sinon une présente ne note plus. */
    @Test
    void lostReentryAndLostExitAreRepaired() throws Exception {
        long id = meeting(-1200);
        joins(id, OMAR, now().minusMinutes(15));
        joins(id, SALMA, now().minusMinutes(15));
        leaves(id, SALMA, now().minusMinutes(5));
        String room = read(id).getRoomKey();
        VIDEO.enter(room, "p" + person(id, SALMA).getId());
        VIDEO.rooms.get(room).remove("p" + person(id, OMAR).getId());
        LocalDateTime t = now();
        rooms.sweep(t);
        assertThat(person(id, SALMA).getLeftAt()).isNull();
        assertThat(person(id, SALMA).getJoinedAt()).isBefore(t);
        assertThat(person(id, OMAR).getLeftAt()).isEqualTo(t);
        assertThat(person(id, NADIA).getJoinedAt()).isNull();
    }

    /** Sans réponse du serveur, un départ ou une fin annoncés ne sont pas crus. */
    @Test
    void anOutageMakesNobodyLeave() throws Exception {
        long id = meeting(-1200);
        joins(id, SALMA, now().minusMinutes(15));
        String room = read(id).getRoomKey();
        VIDEO.down = true;
        event("participant_left", room, "p" + person(id, SALMA).getId(), now())
                .andExpect(status().isOk());
        event("room_finished", room, null, now()).andExpect(status().isOk());
        assertThat(person(id, SALMA).getLeftAt()).isNull();
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
    }

    @Test
    void aLongOutageDoesNotKeepAMeetingLiveForever() throws Exception {
        long id = meeting(-1200);
        joins(id, OMAR, now().minusMinutes(15));
        LocalDateTime end = read(id).getEndTime();
        VIDEO.down = true;
        rooms.sweep(end.plusMinutes(59));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        rooms.sweep(end.plusMinutes(60));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.ENDED);
        assertThat(person(id, OMAR).getAttendance()).isEqualTo(MeetingAttendance.PRESENT);
    }

    /** Visio retirée du serveur : la réunion finit à son heure. */
    @Test
    void aVideoServerSwitchedOffEndsMeetingsOnTime() throws Exception {
        long id = meeting(-1200);
        joins(id, OMAR, now().minusMinutes(15));
        LocalDateTime end = read(id).getEndTime();
        VideoGateway off = mock(VideoGateway.class);
        MeetingRoomService without =
                new MeetingRoomService(
                        meetings, participants, access, service, off, tokens, settings, txm);
        without.sweep(end.minusMinutes(1));
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.LIVE);
        without.sweep(end);
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.ENDED);
    }

    /** Reportée alors que quelqu'un attendait déjà : elle ne commence pas la veille. */
    @Test
    void aMovedMeetingDoesNotStartEarly() throws Exception {
        long id = meeting(300);
        String room = read(id).getRoomKey();
        VIDEO.enter(room, "p" + person(id, SALMA).getId());
        Map<String, Object> in =
                Map.of(
                        "title", "Point",
                        "startTime", iso(TEN),
                        "endTime", iso(TEN.plusHours(1)),
                        "participants", List.of(SALMA.id(), NADIA.id()),
                        "agenda", List.of());
        call(OMAR, put("/api/v1/meetings/" + id).content(text(in))).andExpect(status().isOk());
        rooms.sweep(now());
        assertThat(read(id).getStatus()).isEqualTo(MeetingStatus.PLANNED);
        assertThat(person(id, SALMA).getJoinedAt()).isNull();
        assertThat(VIDEO.rooms.get(room)).isEmpty();
        VIDEO.enter(room, "p1");
        commit();
        eventually(() -> assertThat(VIDEO.rooms).isEmpty());
    }

    /** Deux onglets : la demande du second n'efface pas l'entrée déjà notée du premier. */
    @Test
    void askingAgainKeepsTheEntryTime() throws Exception {
        long id = meeting(0);
        long salma = person(id, SALMA).getId();
        LocalDateTime t = now();
        jdbc.update(
                "UPDATE meeting_participant SET joined_at = ? WHERE id = ?",
                Timestamp.valueOf(t),
                salma);
        enter(SALMA, id).andExpect(status().isOk());
        assertThat(person(id, SALMA).getReply()).isEqualTo(MeetingReply.ACCEPTED);
        assertThat(person(id, SALMA).getJoinedAt()).isEqualTo(t);
    }

    @Test
    void sweepClosesOnlyRoomsOfFinishedMeetings() throws Exception {
        long id = meeting(0);
        String room = read(id).getRoomKey();
        jdbc.update(
                "UPDATE meeting SET status = 'ENDED', ended_at = CURRENT_TIMESTAMP WHERE id = ?",
                id);
        em.clear();
        VIDEO.enter(room, "p1");
        VIDEO.enter("salle-d-un-autre-atlas", "p1");
        rooms.sweep(now());
        assertThat(VIDEO.rooms).containsOnlyKeys("salle-d-un-autre-atlas");
    }

    // ------------------------------------------------------------------ conduire la réunion

    @Test
    void muteIsForHostAndManagement() throws Exception {
        long id = meeting(0, SALMA);
        joins(id, SALMA, now());
        VIDEO.tracks = "[{\"sid\":\"TR_1\",\"source\":\"MICROPHONE\"}]";
        long salma = person(id, SALMA).getId();
        String mute = "/api/v1/meetings/" + id + "/participants/" + salma + "/mute";
        refused(call(SALMA, post(mute)), 403, "MEETING_NOT_HOST");
        refused(call(SALMA, post("/api/v1/meetings/" + id + "/end")), 403, "MEETING_NOT_HOST");
        call(AILLEURS, post(mute)).andExpect(status().isNotFound());
        assertThat(VIDEO.calls("MutePublishedTrack")).isEmpty();
        call(OMAR, post(mute)).andExpect(status().isNoContent());
        call(CHEF, post(mute)).andExpect(status().isNoContent());
        assertThat(VIDEO.calls("MutePublishedTrack")).hasSize(2);
        assertThat(VIDEO.calls("MutePublishedTrack"))
                .allMatch(c -> c.body().path("muted").asBoolean());
        long stranger = person(meeting(0), NADIA).getId();
        call(OMAR, post("/api/v1/meetings/" + id + "/participants/" + stranger + "/mute"))
                .andExpect(status().isNotFound());
        VIDEO.down = true;
        refused(call(OMAR, post(mute)), 503, "VIDEO_UNAVAILABLE");
    }

    /** Validé pour de vrai : la salle se ferme après l'enregistrement. */
    @Test
    void endForAllDeletesRoom() throws Exception {
        long id = meeting(0);
        joins(id, OMAR, now());
        String room = read(id).getRoomKey();
        call(OMAR, post("/api/v1/meetings/" + id + "/end")).andExpect(status().isOk());
        assertThat(VIDEO.rooms).containsKey(room);
        commit();
        eventually(() -> assertThat(VIDEO.rooms).isEmpty());
    }

    @Test
    void outageDoesNotPreventTheEnd() throws Exception {
        long id = meeting(0);
        joins(id, OMAR, now());
        VIDEO.down = true;
        call(OMAR, post("/api/v1/meetings/" + id + "/end")).andExpect(status().isOk());
        String state = "SELECT status FROM meeting WHERE id = " + id;
        commitThen(() -> assertThat(jdbc.queryForObject(state, String.class)).isEqualTo("ENDED"));
    }

    @Test
    void removedGuestLeavesTheRoomAndCancelClosesIt() throws Exception {
        long id = meeting(300);
        String room = read(id).getRoomKey();
        String salma = "p" + person(id, SALMA).getId();
        VIDEO.enter(room, salma);
        Meeting m = read(id);
        Map<String, Object> in =
                Map.of(
                        "title", "Point",
                        "startTime", iso(m.getStartTime()),
                        "endTime", iso(m.getEndTime()),
                        "participants", List.of(NADIA.id()),
                        "agenda", List.of());
        call(OMAR, put("/api/v1/meetings/" + id).content(text(in))).andExpect(status().isOk());
        long other = meeting(300);
        VIDEO.enter(read(other).getRoomKey(), "p1");
        call(OMAR, post("/api/v1/meetings/" + other + "/cancel")).andExpect(status().isOk());
        commit();
        eventually(() -> assertThat(VIDEO.rooms).containsOnlyKeys(room));
        eventually(() -> assertThat(VIDEO.rooms.get(room)).isEmpty());
    }

    /** La salle se ferme en arrière-plan, juste après l'enregistrement. */
    private static void eventually(Runnable check) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            try {
                check.run();
                return;
            } catch (AssertionError e) {
                Thread.sleep(100);
            }
        }
        check.run();
    }

    private void commit() {
        commitThen(() -> {});
    }

    private void commitThen(Runnable check) {
        TestTransaction.flagForCommit();
        TestTransaction.end();
        try {
            check.run();
        } finally {
            states.erase(ORG);
            states.erase(OTHER_ORG);
            TestTransaction.start();
        }
    }
}
