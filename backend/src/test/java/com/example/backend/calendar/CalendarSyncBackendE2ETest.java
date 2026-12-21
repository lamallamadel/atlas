package com.example.backend.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Agenda Google ou Outlook d'un agent, contre de faux serveurs Google et Microsoft : connexion
 * OAuth (state à usage unique, jetons chiffrés, jamais renvoyés), rendez-vous poussés, modifiés,
 * retirés à l'annulation, plages occupées relevées, accès retiré → « à reconnecter ».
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
class CalendarSyncBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-AGENDA";
    private static final String AGENT = "agent-agenda";
    // Retour OAuth du socle des intégrations (SF-15, lot 1.4).
    private static final String CALLBACK = "/api/v1/portal/integrations/oauth/callback";
    private static final String EXPIRED =
            "https://atlas.test/pro/parametres/integrations?connexion=expiree";

    @Autowired private GoogleCalendarProvider google;
    @Autowired private MicrosoftCalendarProvider microsoft;
    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private AppointmentRepository appointments;
    @Autowired private OrgScope orgScope;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CalendarBusyBlockRepository busy;
    @Autowired private CalendarEventLinkRepository links;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private IntegrationConnectionRepository connections;

    private HttpServer fake;
    /** Secret du cookie posé au dernier départ, que le navigateur renvoie au retour. */
    private String browser;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private volatile boolean revoked;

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

    private void handle(HttpExchange x) throws IOException {
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String path = x.getRequestURI().getPath();
        calls.add(
                x.getRequestMethod()
                        + " "
                        + path
                        + " "
                        + URLDecoder.decode(body, StandardCharsets.UTF_8));
        String auth = x.getRequestHeaders().getFirst("Authorization");
        String out;
        int code = 200;
        if (path.endsWith("/token")) {
            out =
                    revoked
                            ? "{\"error\":\"invalid_grant\"}"
                            : "{\"access_token\":\"at-secret-123\",\"refresh_token\":\"rt-secret-456\",\"expires_in\":3600}";
            code = revoked ? 400 : 200;
        } else if (revoked || auth == null || !auth.equals("Bearer at-secret-123")) {
            code = 401;
            out = "{}";
        } else if (path.equals("/userinfo")) {
            out = "{\"email\":\"agent@gmail.test\"}";
        } else if (path.equals("/graph/me")) {
            out = "{\"mail\":\"agent@outlook.test\"}";
        } else if (path.endsWith("/events") && x.getRequestMethod().equals("POST")) {
            out = "{\"id\":\"evt-" + calls.size() + "\"}";
        } else if (path.contains("/events/") && x.getRequestMethod().equals("DELETE")) {
            code = 204;
            out = "";
        } else if (path.contains("/events/")) {
            out = "{\"id\":\"same\"}";
        } else if (path.endsWith("/freeBusy")) {
            out =
                    "{\"calendars\":{\"primary\":{\"busy\":[{\"start\":\""
                            + tomorrow(13)
                            + "Z\",\"end\":\""
                            + tomorrow(14)
                            + "Z\"}]}}}";
        } else if (path.equals("/graph/me/calendarView")) {
            out =
                    "{\"value\":[{\"start\":{\"dateTime\":\""
                            + tomorrow(15)
                            + ".0000000\"},\"end\":{\"dateTime\":\""
                            + tomorrow(16)
                            + ".0000000\"},\"showAs\":\"busy\"},{\"start\":{\"dateTime\":\""
                            + tomorrow(17)
                            + ".0000000\"},\"end\":{\"dateTime\":\""
                            + tomorrow(18)
                            + ".0000000\"},\"showAs\":\"free\"}]}";
        } else {
            code = 404;
            out = "{}";
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, code == 204 ? -1 : b.length);
        if (code != 204) {
            x.getResponseBody().write(b);
        }
        x.close();
    }

    private static String tomorrow(int hour) {
        return LocalDate.now().plusDays(1).atTime(hour, 0, 0).toString();
    }

    /** Retour de l'éditeur dans le navigateur qui a lancé la connexion (avec son cookie). */
    private MockHttpServletRequestBuilder fromBrowser(String url) {
        MockHttpServletRequestBuilder b = get(url);
        return browser == null ? b : b.cookie(new Cookie(OAuthBrowserCookie.NAME, browser));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, ORG).with(asUser(ORG, AGENT, "AGENT"));
    }

    private long appointment(int hour, AppointmentStatus status) {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName("Samira Bennani").persist();
        return orgScope.as(
                ORG,
                () -> {
                    AppointmentEntity a = new AppointmentEntity();
                    a.setOrgId(ORG);
                    a.setDossier(dossiers.findById(d.getId()).orElseThrow());
                    a.setStartTime(LocalDate.now().plusDays(2).atTime(hour, 0));
                    a.setEndTime(LocalDate.now().plusDays(2).atTime(hour + 1, 0));
                    a.setLocation("12 rue de Fès, Tanger");
                    a.setAssignedTo(AGENT);
                    a.setStatus(status);
                    a.setCreatedAt(LocalDateTime.now());
                    a.setUpdatedAt(LocalDateTime.now());
                    return appointments.save(a).getId();
                });
    }

    private String connect(String provider) throws Exception {
        MockHttpServletResponse started =
                mockMvc.perform(as(post("/api/v1/calendar/connect/" + provider)))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        // Le départ pose le cookie qui lie la connexion à ce navigateur.
        assertThat(started.getHeaders("Set-Cookie"))
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith(OAuthBrowserCookie.NAME + "=")
                                        .contains("Path=/api/v1/portal")
                                        .contains("Secure")
                                        .contains("HttpOnly")
                                        .contains("SameSite=Lax"));
        browser = started.getCookie(OAuthBrowserCookie.NAME).getValue();
        JsonNode r = objectMapper.readTree(started.getContentAsString());
        String url = r.get("authorizationUrl").asText();
        String state = url.replaceAll(".*[?&]state=([^&]+).*", "$1");
        return URLDecoder.decode(state, StandardCharsets.UTF_8) + "|" + url;
    }

    @Test
    void googleConnectionPushesAppointmentsAndReadsBusyTimes() throws Exception {
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableProviders[0]").value("GOOGLE"))
                .andExpect(jsonPath("$.availableProviders[1]").value("MICROSOFT"))
                .andExpect(jsonPath("$.provider").doesNotExist());
        long rdv = appointment(10, AppointmentStatus.SCHEDULED);
        appointment(15, AppointmentStatus.CANCELLED);

        String[] started = connect("google").split("\\|", 2);
        assertThat(started[1])
                .contains("client_id=google-client")
                .contains("access_type=offline")
                .contains("calendar.events")
                .contains(
                        "redirect_uri=https%3A%2F%2Fatlas.test%2Fapi%2Fv1%2Fportal%2Fintegrations"
                                + "%2Foauth%2Fcallback");

        // Retour du navigateur, sans session Atlas.
        mockMvc.perform(
                        fromBrowser(CALLBACK + "?code=code-1&state="
                                        + started[0]))
                .andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        "https://atlas.test/pro/parametres/agenda?agenda=connecte"))
                // La connexion terminée, le cookie est effacé.
                .andExpect(cookie().maxAge(OAuthBrowserCookie.NAME, 0));
        // Le même « state » ne sert pas deux fois.
        mockMvc.perform(fromBrowser(CALLBACK + "?code=code-1&state=" + started[0]))
                .andExpect(header().string("Location", EXPIRED));
        // La première synchronisation part après commit (CalendarSyncService.onConnectionChanged),
        // que ce test transactionnel ne voit pas : on la demande.
        mockMvc.perform(as(post("/api/v1/calendar/sync"))).andExpect(status().isOk());

        assertThat(calls)
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith("POST /token")
                                        .contains("code=code-1")
                                        .contains("client_secret=google-secret"));
        assertThat(
                        calls.stream()
                                .filter(
                                        c ->
                                                c.startsWith(
                                                        "POST /calendar/v3/calendars/primary/events"))
                                .toList())
                .singleElement()
                .satisfies(
                        c ->
                                assertThat(c)
                                        .contains("Rendez-vous Atlas — Samira Bennani")
                                        .contains("12 rue de Fès")
                                        .contains("https://atlas.test/pro/dossiers/"));

        String body =
                mockMvc.perform(as(get("/api/v1/calendar")))
                        .andExpect(jsonPath("$.provider").value("GOOGLE"))
                        .andExpect(jsonPath("$.accountEmail").value("agent@gmail.test"))
                        .andExpect(jsonPath("$.status").value("CONNECTED"))
                        .andExpect(jsonPath("$.eventsPushed").value(1))
                        .andExpect(jsonPath("$.busyBlocks").value(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain("secret");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT access_token_encrypted FROM integration_connection"
                                        + " WHERE user_id = ? AND product = 'CALENDAR'",
                                String.class,
                                AGENT))
                .isNotBlank()
                .doesNotContain("at-secret-123");
        // 13 h – 14 h UTC, rangé à l'heure de Casablanca. Le décalage vient des règles du fuseau
        // (UTC+1, puis UTC+0 depuis fin 2026 selon la tzdb 2026e) : il n'est pas écrit en dur.
        // (lu par Hibernate : le JDBC brut compte en UTC, cf. hibernate.jdbc.time_zone)
        int expectedHour =
                LocalDate.now()
                        .plusDays(1)
                        .atTime(13, 0)
                        .atOffset(ZoneOffset.UTC)
                        .atZoneSameInstant(ZoneId.of("Africa/Casablanca"))
                        .getHour();
        assertThat(
                        orgScope.as(
                                ORG,
                                () ->
                                        busy.findBusy(
                                                ORG,
                                                List.of(AGENT),
                                                LocalDateTime.now(),
                                                LocalDateTime.now().plusDays(3))))
                .singleElement()
                .satisfies(b -> assertThat(b.getStartAt().getHour()).isEqualTo(expectedHour));

        // Rendez-vous déplacé → modifié ; annulé → retiré.
        orgScope.run(
                ORG,
                () -> {
                    AppointmentEntity a = appointments.findById(rdv).orElseThrow();
                    a.setStartTime(a.getStartTime().plusHours(1));
                    a.setEndTime(a.getEndTime().plusHours(1));
                    appointments.save(a);
                });
        calls.clear();
        mockMvc.perform(as(post("/api/v1/calendar/sync"))).andExpect(status().isOk());
        assertThat(calls)
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith(
                                                "PATCH /calendar/v3/calendars/primary/events/"));
        assertThat(calls)
                .noneSatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith("POST /calendar/v3/calendars/primary/events"));
        orgScope.run(
                ORG,
                () -> {
                    AppointmentEntity a = appointments.findById(rdv).orElseThrow();
                    a.setStatus(AppointmentStatus.CANCELLED);
                    appointments.save(a);
                });
        calls.clear();
        mockMvc.perform(as(post("/api/v1/calendar/sync")))
                .andExpect(jsonPath("$.eventsPushed").value(0));
        assertThat(calls)
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith(
                                                "DELETE /calendar/v3/calendars/primary/events/"));

        // Accès retiré chez Google : « à reconnecter », pas d'erreur 500.
        revoked = true;
        jdbc.update(
                "UPDATE integration_connection SET token_expires_at = ?"
                        + " WHERE user_id = ? AND product = 'CALENDAR'",
                LocalDateTime.now().minusHours(1),
                AGENT);
        mockMvc.perform(as(post("/api/v1/calendar/sync")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECONNECT"))
                .andExpect(
                        jsonPath("$.lastError")
                                .value("L’accès à votre agenda a été retiré : reconnectez-le."));

        // Déconnexion.
        revoked = false;
        mockMvc.perform(as(delete("/api/v1/calendar"))).andExpect(status().isNoContent());
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").doesNotExist());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM calendar_busy_block WHERE user_id = ?",
                                Long.class,
                                AGENT))
                .isZero();
    }

    @Test
    void outlookConnectionSkipsFreeEvents_andBadOrForeignCallbacksConnectNothing()
            throws Exception {
        appointment(9, AppointmentStatus.SCHEDULED);
        String[] started = connect("microsoft").split("\\|", 2);
        assertThat(started[1])
                .contains("client_id=ms-client")
                .contains("Calendars.ReadWrite")
                .contains("offline_access");

        // Refus de l'utilisateur chez Microsoft : rien n'est connecté.
        mockMvc.perform(
                        fromBrowser(CALLBACK + "?error=access_denied&state="
                                        + started[0]))
                .andExpect(
                        header().string(
                                        "Location",
                                        "https://atlas.test/pro/parametres/agenda?agenda=refus"));
        mockMvc.perform(fromBrowser(CALLBACK + "?code=x&state=inventé"))
                .andExpect(header().string("Location", EXPIRED));
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").doesNotExist());

        started = connect("microsoft").split("\\|", 2);
        mockMvc.perform(
                        fromBrowser(CALLBACK + "?code=code-2&state="
                                        + started[0]))
                .andExpect(
                        header().string(
                                        "Location",
                                        "https://atlas.test/pro/parametres/agenda?agenda=connecte"));
        mockMvc.perform(as(post("/api/v1/calendar/sync"))).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").value("MICROSOFT"))
                .andExpect(jsonPath("$.accountEmail").value("agent@outlook.test"))
                .andExpect(jsonPath("$.eventsPushed").value(1))
                // L'événement « disponible » (showAs free) n'est pas une plage occupée.
                .andExpect(jsonPath("$.busyBlocks").value(1));
        assertThat(calls)
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith("POST /graph/me/events")
                                        .contains("\"timeZone\":\"UTC\""));

        // Autre agence : ne voit pas cette connexion.
        mockMvc.perform(
                        get("/api/v1/calendar")
                                .header(TENANT_HEADER, "ORG-AUTRE")
                                .with(asUser("ORG-AUTRE", AGENT, "AGENT")))
                .andExpect(jsonPath("$.provider").doesNotExist());
        mockMvc.perform(as(post("/api/v1/calendar/connect/yahoo")))
                .andExpect(status().isBadRequest());

        // L'agenda est une application du socle : visible au catalogue, déliée par sa route.
        String catalog =
                mockMvc.perform(as(get("/api/v1/integrations/catalog")))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode outlook = null;
        for (JsonNode app : objectMapper.readTree(catalog)) {
            if ("MICROSOFT".equals(app.get("provider").asText())) {
                outlook = app;
            }
        }
        assertThat(outlook).isNotNull();
        assertThat(outlook.get("product").asText()).isEqualTo("CALENDAR");
        assertThat(outlook.get("label").asText()).isEqualTo("Outlook");
        assertThat(outlook.get("connection").get("status").asText()).isEqualTo("CONNECTEE");
        assertThat(catalog).doesNotContain("at-secret-123");

        calls.clear();
        long id = outlook.get("connection").get("id").asLong();
        mockMvc.perform(as(delete("/api/v1/integrations/connections/" + id)))
                .andExpect(status().isNoContent());
        // Les rendez-vous poussés sont retirés de l'agenda, et rien ne reste de la connexion.
        assertThat(calls).anySatisfy(c -> assertThat(c).startsWith("DELETE /graph/me/events/"));
        assertThat(links.countByConnectionId(id)).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM calendar_busy_block"
                                        + " WHERE integration_connection_id = ?",
                                Long.class,
                                id))
                .isZero();
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").doesNotExist());
    }

    private static final String CONNECTED =
            "https://atlas.test/pro/parametres/agenda?agenda=connecte";

    private void linkThrough(String provider, String code) throws Exception {
        String state = connect(provider).split("\\|", 2)[0];
        mockMvc.perform(fromBrowser(CALLBACK + "?code=" + code + "&state=" + state))
                .andExpect(header().string("Location", CONNECTED));
    }

    /** La transaction du test, que les requêtes rejoignent, peut-elle encore être validée ? */
    private boolean transactionStillValid() {
        return !transactionManager
                .getTransaction(new DefaultTransactionDefinition())
                .isRollbackOnly();
    }

    @Test
    void linkingOutlookReplacesGoogle_andAPausedCalendarStillDisconnects() throws Exception {
        appointment(10, AppointmentStatus.SCHEDULED);
        linkThrough("google", "code-g");
        mockMvc.perform(as(post("/api/v1/calendar/sync"))).andExpect(status().isOk());

        // Un seul agenda à la fois : relier Outlook ferme Google et en retire les rendez-vous.
        calls.clear();
        linkThrough("microsoft", "code-m");
        assertThat(calls)
                .anySatisfy(
                        c ->
                                assertThat(c)
                                        .startsWith(
                                                "DELETE /calendar/v3/calendars/primary/events/"));
        // Lu par le dépôt : la fermeture de Google est encore dans la session, pas en base.
        assertThat(
                        orgScope.as(
                                ORG,
                                () ->
                                        connections.findByOrgIdAndUserIdOrderByIdAsc(
                                                ORG, AGENT)))
                .extracting(c -> c.getProvider() + " " + c.getStatus())
                .containsExactly("GOOGLE DECONNECTEE", "MICROSOFT CONNECTEE");
        mockMvc.perform(as(post("/api/v1/calendar/sync")))
                .andExpect(jsonPath("$.provider").value("MICROSOFT"))
                .andExpect(jsonPath("$.eventsPushed").value(1));

        // Accès retiré chez Microsoft : « à reconnecter », avec des événements encore rattachés.
        revoked = true;
        jdbc.update(
                "UPDATE integration_connection SET token_expires_at = ?"
                        + " WHERE user_id = ? AND provider = 'MICROSOFT'",
                LocalDateTime.now().minusHours(1),
                AGENT);
        mockMvc.perform(as(post("/api/v1/calendar/sync")))
                .andExpect(jsonPath("$.status").value("RECONNECT"));
        assertThat(transactionStillValid()).isTrue();

        // Le délier marche quand même : le retrait des événements échoue sans tout annuler.
        mockMvc.perform(as(delete("/api/v1/calendar"))).andExpect(status().isNoContent());
        assertThat(transactionStillValid()).isTrue();
        mockMvc.perform(as(get("/api/v1/calendar")))
                .andExpect(jsonPath("$.provider").doesNotExist());
    }
}
