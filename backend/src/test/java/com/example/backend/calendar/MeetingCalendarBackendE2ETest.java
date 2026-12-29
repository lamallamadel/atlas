package com.example.backend.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entitlement.Feature;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Réunions d'équipe envoyées dans l'agenda relié de chaque participant (SF-32, EX-MTG-019). Le faux
 * Google garde les événements et les rend, comme le vrai, dans ses plages occupées.
 */
@BackendE2ETest
@TestPropertySource(
        properties = {
            "atlas.calendar.google.client-id=google-client",
            "atlas.calendar.google.client-secret=google-secret",
            "atlas.consent.public-base-url=https://atlas.test"
        })
class MeetingCalendarBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-MEETING-CAL";
    private static final String HOST = "mc-omar";
    private static final String GUEST = "mc-salma";
    private static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    private static final LocalDateTime TEN = OpenSlot.in(3, 10);

    @Autowired private GoogleCalendarProvider google;
    @Autowired private AgencyStates states;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager em;
    @MockitoSpyBean private TeamDirectoryService team;

    private HttpServer fake;
    private final Map<String, JsonNode> events = new ConcurrentHashMap<>();
    private final AtomicInteger writes = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        google.pointTo("http://127.0.0.1:" + fake.getAddress().getPort());
        states.agency(ORG);
        List<TeamMemberResponse> all =
                Stream.of(HOST, GUEST)
                        .map(u -> new TeamMemberResponse(u, "Nom " + u, null, "AGENT", true))
                        .toList();
        doReturn(new TeamDirectoryService.Team(all, true)).when(team).team(eq(ORG), anyBoolean());
    }

    @AfterEach
    void stop() {
        // Le cache des modules survit au retour en arrière de la transaction.
        states.moduleOn(ORG, Feature.MODULE_MEETING);
        fake.stop(0);
        google.pointTo("http://127.0.0.1:9");
    }

    private void handle(HttpExchange x) throws IOException {
        byte[] in = x.getRequestBody().readAllBytes();
        String path = x.getRequestURI().getPath();
        String method = x.getRequestMethod();
        String id = path.substring(path.lastIndexOf('/') + 1);
        int code = 200;
        String out = "{}";
        if (path.endsWith("/token")) {
            out = "{\"access_token\":\"at\",\"refresh_token\":\"rt\",\"expires_in\":3600}";
        } else if (path.equals("/userinfo")) {
            out = "{\"email\":\"salma@gmail.test\"}";
        } else if (path.endsWith("/freeBusy")) {
            List<Map<String, String>> busy = new ArrayList<>();
            for (JsonNode e : events.values()) {
                busy.add(
                        Map.of(
                                "start", e.path("start").path("dateTime").asText(),
                                "end", e.path("end").path("dateTime").asText()));
            }
            out =
                    objectMapper.writeValueAsString(
                            Map.of("calendars", Map.of("primary", Map.of("busy", busy))));
        } else if (method.equals("POST") && path.endsWith("/events")) {
            String created = "evt-" + writes.incrementAndGet();
            events.put(created, objectMapper.readTree(in));
            out = "{\"id\":\"" + created + "\"}";
        } else if (method.equals("PATCH")) {
            writes.incrementAndGet();
            events.put(id, objectMapper.readTree(in));
            out = "{\"id\":\"" + id + "\"}";
        } else if (method.equals("DELETE")) {
            events.remove(id);
            code = 204;
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, code == 204 ? -1 : b.length);
        if (code != 204) {
            x.getResponseBody().write(b);
        }
        x.close();
    }

    private JsonNode call(String who, MockHttpServletRequestBuilder r) throws Exception {
        String body =
                mockMvc.perform(
                                r.header(TENANT_HEADER, ORG)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .with(asUser(ORG, who, "AGENT")))
                        .andExpect(status().is2xxSuccessful())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        em.flush();
        em.clear();
        return body.isEmpty() ? null : objectMapper.readTree(body);
    }

    /** L'invitée relie son agenda. */
    private void link() throws Exception {
        MockHttpServletResponse started =
                mockMvc.perform(
                                post("/api/v1/calendar/connect/google")
                                        .header(TENANT_HEADER, ORG)
                                        .with(asUser(ORG, GUEST, "AGENT")))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        String state =
                URLDecoder.decode(
                        objectMapper
                                .readTree(started.getContentAsString())
                                .path("authorizationUrl")
                                .asText()
                                .replaceAll(".*[?&]state=([^&]+).*", "$1"),
                        StandardCharsets.UTF_8);
        mockMvc.perform(
                        get("/api/v1/portal/integrations/oauth/callback?code=c&state=" + state)
                                .cookie(
                                        new Cookie(
                                                OAuthBrowserCookie.NAME,
                                                started.getCookie(OAuthBrowserCookie.NAME)
                                                        .getValue())))
                .andExpect(status().isFound());
        em.flush();
        em.clear();
    }

    private JsonNode sync() throws Exception {
        return call(GUEST, post("/api/v1/calendar/sync"));
    }

    private String body(LocalDateTime start) throws Exception {
        Map<String, Object> in = new HashMap<>();
        in.put("title", "Revue des mandats");
        in.put("startTime", start.toString() + ":00");
        in.put("endTime", start.plusHours(1).toString() + ":00");
        in.put("participants", List.of(GUEST));
        in.put("agenda", List.of(Map.of("title", "Mandat de M. Tazi")));
        return objectMapper.writeValueAsString(in);
    }

    private long plan() throws Exception {
        return call(HOST, post("/api/v1/meetings").content(body(TEN)))
                .path("meeting")
                .path("id")
                .asLong();
    }

    private void reply(long id, String reply) throws Exception {
        call(
                GUEST,
                put("/api/v1/meetings/" + id + "/reply").content("{\"reply\":\"" + reply + "\"}"));
    }

    private static String utc(LocalDateTime at) {
        return at.atZone(ZONE).toInstant().toString();
    }

    @Test
    void aMeetingFollowsIntoTheGuestCalendarThenLeavesWhenDeclined() throws Exception {
        link();
        long id = plan();

        JsonNode status = sync();
        assertThat(status.path("eventsPushed").asInt()).isEqualTo(1);
        assertThat(events.values())
                .singleElement()
                .satisfies(
                        e -> {
                            assertThat(e.path("summary").asText()).isEqualTo("Revue des mandats");
                            assertThat(e.path("description").asText())
                                    .contains("https://atlas.test/pro/reunions/" + id);
                            assertThat(e.path("start").path("dateTime").asText())
                                    .isEqualTo(utc(TEN));
                            // L'ordre du jour et les invités restent dans Atlas.
                            assertThat(e.toString()).doesNotContain("Tazi", HOST, GUEST);
                        });
        // La réunion envoyée ne revient pas comme plage occupée de sa propre participante.
        assertThat(status.path("busyBlocks").asInt()).isZero();

        // Sans changement, rien n'est réécrit ; déplacée, l'événement suit.
        int before = writes.get();
        sync();
        assertThat(writes.get()).isEqualTo(before);
        call(HOST, put("/api/v1/meetings/" + id).content(body(TEN.plusHours(3))));
        assertThat(sync().path("busyBlocks").asInt()).isZero();
        assertThat(events.values())
                .singleElement()
                .satisfies(
                        e ->
                                assertThat(e.path("start").path("dateTime").asText())
                                        .isEqualTo(utc(TEN.plusHours(3))));

        reply(id, "DECLINED");
        assertThat(sync().path("eventsPushed").asInt()).isZero();
        assertThat(events).isEmpty();
        reply(id, "ACCEPTED");
        sync();
        assertThat(events).hasSize(1);
    }

    @Test
    void aCancelledMeetingOrARemovedGuestLeavesTheCalendar() throws Exception {
        link();
        long cancelled = plan();
        long without = plan();
        sync();
        assertThat(events).hasSize(2);

        call(HOST, post("/api/v1/meetings/" + cancelled + "/cancel"));
        jdbc.update(
                "DELETE FROM meeting_participant WHERE meeting_id = ? AND user_id = ?",
                without,
                GUEST);
        sync();
        assertThat(events).isEmpty();
    }

    @Test
    void aFinishedMeetingStaysAndDisconnectingWithPurgeRemovesEverything() throws Exception {
        link();
        long id = plan();
        sync();
        LocalDateTime past = LocalDateTime.now().minusDays(3).withNano(0);
        jdbc.update(
                "UPDATE meeting SET status = 'ENDED', start_time = ?, end_time = ?, ended_at = ?"
                        + " WHERE id = ?",
                Timestamp.valueOf(past),
                Timestamp.valueOf(past.plusHours(1)),
                Timestamp.valueOf(past.plusHours(1)),
                id);
        em.clear();
        sync();
        assertThat(events).hasSize(1);

        // « Les effacer aussi » (SF-16, EX-AGD-011) : ce qu'Atlas a ajouté quitte l'agenda.
        call(GUEST, delete("/api/v1/calendar").param("purge", "true"));
        assertThat(events).isEmpty();
    }

    @Test
    void moduleOffTakesUpcomingMeetingsOut() throws Exception {
        link();
        plan();
        sync();
        assertThat(events).hasSize(1);

        states.moduleOff(ORG, Feature.MODULE_MEETING);
        sync();
        assertThat(events).isEmpty();
    }

    /** Tout ce qui se planifie part : 3 mois, au-delà des 90 jours des rendez-vous. */
    @Test
    void theFurthestMeetingIsSentToo() throws Exception {
        link();
        LocalDateTime far = LocalDateTime.now().plusMonths(3).minusDays(1).withHour(10);
        call(
                HOST,
                post("/api/v1/meetings")
                        .content(body(far.withMinute(0).withSecond(0).withNano(0))));
        sync();
        assertThat(events).hasSize(1);
    }
}
