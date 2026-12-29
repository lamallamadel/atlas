package com.example.backend.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-16 : agenda ouvert au manager, rendez-vous à distance avec Meet ou Teams, invitation du client
 * à son choix, retour dans Atlas d'un événement déplacé ou supprimé, choix de l'agenda où écrire,
 * déconnexion qui garde ou efface ce qu'Atlas a ajouté. Contre de faux Google et Microsoft qui
 * gardent leurs événements.
 */
@BackendE2ETest
@TestPropertySource(
        properties = {
            "atlas.calendar.google.client-id=google-client",
            "atlas.calendar.google.client-secret=google-secret",
            "atlas.calendar.microsoft.client-id=ms-client",
            "atlas.calendar.microsoft.client-secret=ms-secret",
            "atlas.consent.public-base-url=https://atlas.test"
        })
class CalendarRoundTripBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-AGENDA-RT";
    private static final String AGENT = "agent-rt";
    private static final String MANAGER = "manager-rt";
    private static final String CALLBACK = "/api/v1/portal/integrations/oauth/callback";
    private static final String MEET = "https://meet.google.com/abc-defg-hij";
    private static final String SECOND = "visites@group.calendar.google.com";
    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");

    @Autowired private GoogleCalendarProvider google;
    @Autowired private MicrosoftCalendarProvider microsoft;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AppointmentRepository appointments;
    @Autowired private OrgScope orgScope;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;

    private HttpServer fake;
    private String browser;

    /** Événements de l'éditeur, par identifiant ; « calendar » dit où il est rangé. */
    private final Map<String, ObjectNode> events = new ConcurrentHashMap<>();

    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final AtomicInteger ids = new AtomicInteger();

    /** Compte Outlook personnel : Graph refuse une réunion Teams. */
    private volatile boolean personalOutlook;

    @BeforeEach
    void fakeProviders() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        String base = "http://127.0.0.1:" + fake.getAddress().getPort();
        google.pointTo(base);
        microsoft.pointTo(base);
    }

    @AfterEach
    void stop() {
        fake.stop(0);
        google.pointTo("http://127.0.0.1:9");
        microsoft.pointTo("http://127.0.0.1:9");
    }

    // ── faux éditeurs ────────────────────────────────────────────────────────

    private void handle(HttpExchange x) throws IOException {
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = x.getRequestURI().getPath();
        String method = x.getRequestMethod();
        calls.add(method + " " + path + " " + body);
        int code = 200;
        String out = "{}";
        if (path.endsWith("/token")) {
            out = "{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":3600}";
        } else if (path.equals("/userinfo")) {
            out = "{\"email\":\"agent@gmail.test\"}";
        } else if (path.equals("/graph/me")) {
            out = "{\"mail\":\"agent@outlook.test\"}";
        } else if (path.endsWith("/freeBusy")) {
            out = "{\"calendars\":{\"primary\":{\"busy\":[]}}}";
        } else if (path.equals("/graph/me/calendarView")) {
            out = "{\"value\":[]}";
        } else if (path.equals("/calendar/v3/users/me/calendarList")) {
            out =
                    "{\"items\":[{\"id\":\"agent@gmail.test\",\"summary\":\"agent@gmail.test\","
                            + "\"primary\":true},{\"id\":\""
                            + SECOND
                            + "\",\"summary\":\"Visites\"}]}";
        } else if (path.startsWith("/calendar/v3/calendars/")) {
            String rest = path.substring("/calendar/v3/calendars/".length());
            String calendar = rest.substring(0, rest.indexOf('/'));
            String id = rest.endsWith("/events") ? null : rest.substring(rest.lastIndexOf('/') + 1);
            Object[] r = googleEvent(method, calendar, id, body);
            code = (int) r[0];
            out = (String) r[1];
        } else if (path.startsWith("/graph/me/")) {
            Object[] r = graphEvent(method, path, body);
            code = (int) r[0];
            out = (String) r[1];
        } else {
            code = 404;
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, code == 204 ? -1 : b.length);
        if (code != 204) {
            x.getResponseBody().write(b);
        }
        x.close();
    }

    private Object[] googleEvent(String method, String calendar, String id, String body)
            throws IOException {
        if (method.equals("POST")) {
            ObjectNode e = (ObjectNode) objectMapper.readTree(body);
            String created = "g-" + ids.incrementAndGet();
            e.put("id", created).put("etag", "\"1\"").put("status", "confirmed");
            e.put("calendar", calendar);
            if (e.path("conferenceData").has("createRequest")) {
                e.put("hangoutLink", MEET);
            }
            e.remove("conferenceData");
            events.put(created, e);
            return new Object[] {200, e.toString()};
        }
        ObjectNode e = events.get(id);
        if (e == null || !calendar.equals(e.path("calendar").asText())) {
            return new Object[] {404, "{}"};
        }
        switch (method) {
            case "GET" -> {
                return new Object[] {200, e.toString()};
            }
            case "PATCH" -> {
                ObjectNode patch = (ObjectNode) objectMapper.readTree(body);
                patch.remove("conferenceData");
                e.setAll(patch);
                bump(e, "etag");
                return new Object[] {200, e.toString()};
            }
            case "DELETE" -> {
                events.remove(id);
                return new Object[] {204, ""};
            }
            default -> {
                return new Object[] {405, "{}"};
            }
        }
    }

    private Object[] graphEvent(String method, String path, String body) throws IOException {
        if (method.equals("POST") && path.endsWith("/events")) {
            ObjectNode e = (ObjectNode) objectMapper.readTree(body);
            if (e.path("isOnlineMeeting").asBoolean(false)) {
                if (personalOutlook) {
                    return new Object[] {400, "{\"error\":{\"code\":\"ErrorInvalidRequest\"}}"};
                }
                e.putObject("onlineMeeting")
                        .put("joinUrl", "https://teams.microsoft.com/l/meetup-join/xyz");
            }
            String created = "m-" + ids.incrementAndGet();
            e.put("id", created).put("changeKey", "1").put("calendar", path);
            events.put(created, e);
            return new Object[] {201, e.toString()};
        }
        String id = path.substring(path.lastIndexOf('/') + 1);
        ObjectNode e = events.get(id);
        if (e == null) {
            return new Object[] {404, "{}"};
        }
        switch (method) {
            case "GET" -> {
                return new Object[] {200, e.toString()};
            }
            case "PATCH" -> {
                e.setAll((ObjectNode) objectMapper.readTree(body));
                bump(e, "changeKey");
                return new Object[] {200, e.toString()};
            }
            case "DELETE" -> {
                events.remove(id);
                return new Object[] {204, ""};
            }
            default -> {
                return new Object[] {405, "{}"};
            }
        }
    }

    private static void bump(ObjectNode e, String field) {
        String v = e.path(field).asText("0").replace("\"", "");
        int n = Integer.parseInt(v) + 1;
        e.put(field, field.equals("etag") ? "\"" + n + "\"" : String.valueOf(n));
    }

    /** Le membre déplace l'événement dans son agenda. */
    private void movedByMember(ObjectNode e, LocalDateTime start, LocalDateTime end) {
        e.putObject("start").put("dateTime", start.atZone(ZONE).toInstant().toString());
        e.putObject("end").put("dateTime", end.atZone(ZONE).toInstant().toString());
        bump(e, "etag");
    }

    // ── outils ───────────────────────────────────────────────────────────────

    private MockHttpServletRequestBuilder as(
            String who, String role, MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, ORG).with(asUser(ORG, who, role));
    }

    private MockHttpServletRequestBuilder agent(MockHttpServletRequestBuilder b) {
        return as(AGENT, "AGENT", b);
    }

    private void link(String who, String role, String provider) throws Exception {
        MockHttpServletResponse started =
                mockMvc.perform(as(who, role, post("/api/v1/calendar/connect/" + provider)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        browser = started.getCookie(OAuthBrowserCookie.NAME).getValue();
        String url =
                objectMapper
                        .readTree(started.getContentAsString())
                        .get("authorizationUrl")
                        .asText();
        String state =
                URLDecoder.decode(
                        url.replaceAll(".*[?&]state=([^&]+).*", "$1"), StandardCharsets.UTF_8);
        mockMvc.perform(
                        get(CALLBACK + "?code=c&state=" + state)
                                .cookie(new Cookie(OAuthBrowserCookie.NAME, browser)))
                .andExpect(
                        header().string(
                                        "Location",
                                        "https://atlas.test/pro/parametres/agenda?agenda=connecte"));
    }

    private JsonNode sync() throws Exception {
        String body =
                mockMvc.perform(agent(post("/api/v1/calendar/sync")))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        em.clear();
        return objectMapper.readTree(body);
    }

    private Dossier dossier(String email) {
        BackendE2ETestDataBuilder.DossierBuilder b =
                data.dossierBuilder().withOrgId(ORG).withLeadName("Samira Bennani");
        b.build().setLeadEmail(email);
        return b.persist();
    }

    private ResultActions book(long dossierId, LocalDateTime start, String extra) throws Exception {
        return mockMvc.perform(
                agent(post("/api/v1/appointments"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"dossierId\":"
                                        + dossierId
                                        + ",\"startTime\":\""
                                        + start
                                        + "\",\"endTime\":\""
                                        + start.plusHours(1)
                                        + "\",\"location\":\"12 rue de Fès\",\"notes\":\"Code"
                                        + " portail 4512\""
                                        + extra
                                        + "}"));
    }

    private long booked(long dossierId, LocalDateTime start, String extra) throws Exception {
        String body =
                book(dossierId, start, extra)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private AppointmentEntity appointment(long id) {
        em.clear();
        return orgScope.as(ORG, () -> appointments.findById(id).orElseThrow());
    }

    private ObjectNode only() {
        assertThat(events).hasSize(1);
        return events.values().iterator().next();
    }

    private List<String> notices() {
        return jdbc.queryForList(
                "SELECT message FROM notification WHERE org_id = ? AND recipient = ? ORDER BY id",
                String.class,
                ORG,
                AGENT);
    }

    private List<String> activities(long dossierId) {
        return jdbc.queryForList(
                "SELECT type FROM activity WHERE dossier_id = ? ORDER BY id",
                String.class,
                dossierId);
    }

    // ── EX-AGD-005 ───────────────────────────────────────────────────────────

    @Test
    void aManagerLinksHisCalendarLikeEveryMember() throws Exception {
        mockMvc.perform(as(MANAGER, "MANAGER", post("/api/v1/calendar/connect/google")))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.authorizationUrl")
                                .value(
                                        org.hamcrest.Matchers.containsString(
                                                "client_id=google-client")));
        link(MANAGER, "MANAGER", "google");
        mockMvc.perform(as(MANAGER, "MANAGER", get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").value("GOOGLE"))
                .andExpect(jsonPath("$.state").value("CONNECTEE"))
                .andExpect(jsonPath("$.onlineMeetings").value("MEET"));
    }

    // ── EX-AGD-006, 007 ──────────────────────────────────────────────────────

    @Test
    void aRemoteAppointmentGetsAMeetLink_andTheClientIsInvitedOnlyWhenTicked() throws Exception {
        link(AGENT, "AGENT", "google");
        Dossier d = dossier("samira@exemple.ma");
        long plain = booked(d.getId(), OpenSlot.in(3, 10), ",\"remote\":true");
        sync();

        // Lien Meet gardé sur le rendez-vous ; aucun invité sans la case (CA-AGD-005, CA-AGD-006).
        ObjectNode e = only();
        assertThat(e.path("attendees")).isEmpty();
        assertThat(appointment(plain).getMeetingUrl()).isEqualTo(MEET);
        assertThat(e.path("description").asText()).contains("Code portail 4512");
        mockMvc.perform(agent(get("/api/v1/appointments/" + plain)))
                .andExpect(jsonPath("$.remote").value(true))
                .andExpect(jsonPath("$.meetingUrl").value(MEET))
                .andExpect(jsonPath("$.clientEmailKnown").value(true));
        // Le lien gardé ne renvoie pas l'événement.
        calls.clear();
        sync();
        assertThat(calls).noneMatch(c -> c.startsWith("PATCH"));

        // Invité : l'adresse du client part chez Google, sans les notes de l'agent.
        mockMvc.perform(
                        agent(put("/api/v1/appointments/" + plain))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"inviteClient\":true}"))
                .andExpect(status().isOk());
        calls.clear();
        sync();
        assertThat(calls).anySatisfy(c -> assertThat(c).startsWith("PATCH").contains("attendees"));
        e = only();
        assertThat(e.path("attendees").get(0).path("email").asText())
                .isEqualTo("samira@exemple.ma");
        assertThat(e.path("description").asText())
                .contains(MEET)
                .doesNotContain("Code portail")
                .doesNotContain("/pro/dossiers/");
        // Le rappel du rendez-vous donne le lien pour lieu (UC-AGD1, étape 4).
        assertThat(appointment(plain).isRemote()).isTrue();

        // Plus à distance : le lien disparaît.
        mockMvc.perform(
                        agent(put("/api/v1/appointments/" + plain))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"remote\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meetingUrl").doesNotExist());
    }

    @Test
    void invitingNeedsTheClientsEmail_andATypedLinkMustBeHttps() throws Exception {
        Dossier noEmail = dossier(null);
        book(noEmail.getId(), OpenSlot.in(3, 10), ",\"inviteClient\":true")
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("AGENDA_CLIENT_EMAIL")));
        book(
                        noEmail.getId(),
                        OpenSlot.in(3, 10),
                        ",\"remote\":true,\"meetingUrl\":\"http://zoom.test/1\"")
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("AGENDA_MEETING_URL")));
        long id =
                booked(
                        noEmail.getId(),
                        OpenSlot.in(3, 10),
                        ",\"remote\":true,\"meetingUrl\":\"https://zoom.test/1\"");
        assertThat(appointment(id).getMeetingUrl()).isEqualTo("https://zoom.test/1");
        mockMvc.perform(agent(get("/api/v1/appointments/" + id)))
                .andExpect(jsonPath("$.clientEmailKnown").value(false))
                .andExpect(jsonPath("$.inviteClient").value(false));
    }

    @Test
    void aPersonalOutlookHasNoTeams_theAgentTypesHisOwnLink() throws Exception {
        personalOutlook = true;
        link(AGENT, "AGENT", "microsoft");
        Dossier d = dossier("samira@exemple.ma");
        long id = booked(d.getId(), OpenSlot.in(3, 11), ",\"remote\":true");
        sync();
        assertThat(only().has("onlineMeeting")).isFalse();
        assertThat(appointment(id).isMeetingLinkUnavailable()).isTrue();
        assertThat(appointment(id).getMeetingUrl()).isNull();
        // Plus de demande Teams à chaque synchronisation.
        calls.clear();
        sync();
        assertThat(calls).noneMatch(c -> c.contains("teamsForBusiness"));

        mockMvc.perform(
                        agent(put("/api/v1/appointments/" + id))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"meetingUrl\":\"https://meet.jit.si/visite-samira\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meetingLinkUnavailable").value(false));
        sync();
        assertThat(only().path("body").path("content").asText())
                .contains("https://meet.jit.si/visite-samira");
    }

    @Test
    void aWorkOutlookAddsTeams() throws Exception {
        link(AGENT, "AGENT", "microsoft");
        Dossier d = dossier("samira@exemple.ma");
        long id = booked(d.getId(), OpenSlot.in(3, 11), ",\"remote\":true,\"inviteClient\":true");
        sync();
        ObjectNode e = only();
        assertThat(e.path("onlineMeetingProvider").asText()).isEqualTo("teamsForBusiness");
        assertThat(e.path("attendees").get(0).path("emailAddress").path("address").asText())
                .isEqualTo("samira@exemple.ma");
        assertThat(appointment(id).getMeetingUrl())
                .isEqualTo("https://teams.microsoft.com/l/meetup-join/xyz");
    }

    // ── EX-AGD-008, 009, R-AGD-05 ────────────────────────────────────────────

    @Test
    void aMoveInTheCalendarMovesTheAppointment_unlessItOverlaps() throws Exception {
        link(AGENT, "AGENT", "google");
        Dossier d = dossier("samira@exemple.ma");
        LocalDateTime ten = OpenSlot.in(3, 10);
        long id = booked(d.getId(), ten, "");
        long other = booked(dossier(null).getId(), ten.withHour(15), "");
        sync();
        ObjectNode e =
                events.values().stream()
                        .filter(
                                x ->
                                        x.path("start")
                                                .path("dateTime")
                                                .asText()
                                                .equals(ten.atZone(ZONE).toInstant().toString()))
                        .findFirst()
                        .orElseThrow();

        // Créneau libre : le rendez-vous Atlas suit, l'historique du dossier le dit (CA-AGD-007).
        movedByMember(e, ten.withHour(12), ten.withHour(13));
        sync();
        AppointmentEntity a = appointment(id);
        assertThat(a.getStartTime()).isEqualTo(ten.withHour(12));
        assertThat(a.getEndTime()).isEqualTo(ten.withHour(13));
        assertThat(activities(d.getId())).contains("APPOINTMENT_MOVED_IN_CALENDAR");
        assertThat(appointment(other).getStartTime()).isEqualTo(ten.withHour(15));

        // Sur l'autre visite : rien ne change dans Atlas, l'événement revient, l'agent est prévenu.
        movedByMember(e, ten.withHour(15), ten.withHour(16));
        sync();
        assertThat(appointment(id).getStartTime()).isEqualTo(ten.withHour(12));
        assertThat(Instant.parse(e.path("start").path("dateTime").asText()))
                .isEqualTo(ten.withHour(12).atZone(ZONE).toInstant());
        assertThat(notices()).last().asString().contains("chevauche un autre rendez-vous");

        // Hors des heures (dimanche, ou 21 h) : refusé de même.
        movedByMember(e, ten.withHour(20), ten.withHour(21));
        sync();
        assertThat(appointment(id).getStartTime()).isEqualTo(ten.withHour(12));
        assertThat(notices()).last().asString().contains("hors des heures");

        // Changé des deux côtés : Atlas garde le sien (R-AGD-05).
        movedByMember(e, ten.withHour(17), ten.withHour(18));
        mockMvc.perform(
                        agent(put("/api/v1/appointments/" + id))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"notes\":\"Apporter le plan\"}"))
                .andExpect(status().isOk());
        sync();
        assertThat(appointment(id).getStartTime()).isEqualTo(ten.withHour(12));
        assertThat(Instant.parse(e.path("start").path("dateTime").asText()))
                .isEqualTo(ten.withHour(12).atZone(ZONE).toInstant());
        assertThat(notices()).last().asString().contains("Atlas garde sa version");
    }

    @Test
    void anEventDeletedInTheCalendarLeavesTheAppointmentToConfirm() throws Exception {
        link(AGENT, "AGENT", "google");
        Dossier d = dossier("samira@exemple.ma");
        long id = booked(d.getId(), OpenSlot.in(4, 10), "");
        sync();
        events.clear();
        sync();

        // Pas annulé, « À confirmer », l'agent prévenu, et rien n'est recréé (CA-AGD-008).
        AppointmentEntity a = appointment(id);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.SCHEDULED);
        assertThat(a.getCalendarRemovedAt()).isNotNull();
        assertThat(events).isEmpty();
        assertThat(notices()).last().asString().contains("à confirmer");
        assertThat(activities(d.getId())).contains("APPOINTMENT_REMOVED_IN_CALENDAR");
        mockMvc.perform(agent(get("/api/v1/appointments/" + id)))
                .andExpect(jsonPath("$.calendarRemovedAt").isNotEmpty());
        sync();
        assertThat(events).isEmpty();

        // L'agent le garde : il revient dans son agenda.
        mockMvc.perform(
                        agent(put("/api/v1/appointments/" + id))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendarRemovedAt").doesNotExist());
        sync();
        assertThat(events).hasSize(1);
    }

    // ── EX-AGD-010 ───────────────────────────────────────────────────────────

    @Test
    void theMemberChoosesTheCalendar_eventsMoveThere() throws Exception {
        link(AGENT, "AGENT", "google");
        booked(dossier(null).getId(), OpenSlot.in(3, 10), "");
        sync();
        assertThat(only().path("calendar").asText()).isEqualTo("primary");

        mockMvc.perform(agent(get("/api/v1/calendar/calendars")))
                .andExpect(jsonPath("$[0].primary").value(true))
                .andExpect(jsonPath("$[0].selected").value(true))
                .andExpect(jsonPath("$[1].name").value("Visites"))
                .andExpect(jsonPath("$[1].selected").value(false));
        mockMvc.perform(
                        agent(put("/api/v1/calendar/target"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"calendarId\":\"inventé\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        agent(put("/api/v1/calendar/target"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"calendarId\":\"" + SECOND + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calendarName").value("Visites"));
        em.clear();
        assertThat(only().path("calendar").asText()).isEqualTo(SECOND);
        // Les synchronisations suivantes y écrivent et y relisent.
        calls.clear();
        sync();
        assertThat(calls).noneMatch(c -> c.contains("/calendars/primary/events"));
        assertThat(events).hasSize(1);
    }

    // ── EX-AGD-011 ───────────────────────────────────────────────────────────

    @Test
    void disconnectingKeepsAtlasEventsUnlessTheMemberErasesThem() throws Exception {
        link(AGENT, "AGENT", "google");
        booked(dossier(null).getId(), OpenSlot.in(3, 10), "");
        sync();
        mockMvc.perform(agent(delete("/api/v1/calendar"))).andExpect(status().isNoContent());
        assertThat(events).hasSize(1);
        em.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM calendar_event_link l JOIN integration_connection c"
                                        + " ON c.id = l.integration_connection_id WHERE c.user_id = ?",
                                Long.class,
                                AGENT))
                .isZero();

        events.clear();
        link(AGENT, "AGENT", "google");
        sync();
        assertThat(events).hasSize(1);
        mockMvc.perform(agent(delete("/api/v1/calendar").param("purge", "true")))
                .andExpect(status().isNoContent());
        assertThat(events).isEmpty();
    }

    /**
     * Le contenu envoyé ne dépend pas de l'heure du serveur : la même saisie, le même événement.
     */
    @Test
    void theEventSentHasNoInviteeByDefault() {
        CalendarProvider.Event ev =
                new CalendarProvider.Event(
                        "t", "d", null, Instant.EPOCH, Instant.EPOCH.plusSeconds(60));
        assertThat(ev.attendees()).isEmpty();
        assertThat(ev.wantsConference()).isFalse();
        assertThat(GoogleCalendarProvider.body(ev).get("attendees")).isEqualTo(new ArrayList<>());
    }
}
