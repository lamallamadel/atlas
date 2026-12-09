package com.example.backend.calendar;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Outlook (Microsoft 365) : OAuth Microsoft identity, événements et vue d'agenda par Graph. */
@Component
public class MicrosoftCalendarProvider implements CalendarProvider {

    static final String SCOPES = "offline_access User.Read Calendars.ReadWrite";

    private final String clientId;
    private final String clientSecret;
    private String authority;
    private String graphUrl;

    public MicrosoftCalendarProvider(
            @Value("${atlas.calendar.microsoft.client-id:}") String clientId,
            @Value("${atlas.calendar.microsoft.client-secret:}") String clientSecret,
            @Value("${atlas.calendar.microsoft.tenant:common}") String tenant,
            @Value("${atlas.calendar.microsoft.login-url:https://login.microsoftonline.com}")
                    String loginUrl,
            @Value("${atlas.calendar.microsoft.graph-url:https://graph.microsoft.com/v1.0}")
                    String graphUrl) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.authority = loginUrl + "/" + tenant + "/oauth2/v2.0";
        this.graphUrl = graphUrl;
    }

    /** Pour les tests : faux serveur Microsoft. */
    void pointTo(String base) {
        this.authority = base + "/oauth";
        this.graphUrl = base + "/graph";
    }

    @Override
    public String id() {
        return MICROSOFT;
    }

    @Override
    public boolean configured() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("client_id", clientId);
        p.put("response_type", "code");
        p.put("redirect_uri", redirectUri);
        p.put("response_mode", "query");
        p.put("scope", SCOPES);
        p.put("prompt", "select_account");
        p.put("state", state);
        return authority + "/authorize?" + CalendarHttp.form(p);
    }

    private Tokens token(Map<String, String> p, String previousRefresh) {
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("scope", SCOPES);
        return GoogleCalendarProvider.tokens(
                CalendarHttp.postForm(authority + "/token", p), previousRefresh);
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "authorization_code");
        p.put("code", code);
        p.put("redirect_uri", redirectUri);
        return token(p, null);
    }

    @Override
    public Tokens refresh(String refreshToken) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "refresh_token");
        p.put("refresh_token", refreshToken);
        return token(p, refreshToken);
    }

    @Override
    public String accountEmail(String accessToken) {
        JsonNode me = CalendarHttp.call("GET", graphUrl + "/me", accessToken, null, Map.of());
        if (me == null) {
            return null;
        }
        String mail = me.path("mail").asText("");
        return mail.isEmpty() ? me.path("userPrincipalName").asText(null) : mail;
    }

    private static Map<String, Object> body(Event e) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("subject", e.title());
        b.put("body", Map.of("contentType", "text", "content", e.description()));
        if (e.location() != null) {
            b.put("location", Map.of("displayName", e.location()));
        }
        b.put("start", Map.of("dateTime", utc(e.start()), "timeZone", "UTC"));
        b.put("end", Map.of("dateTime", utc(e.end()), "timeZone", "UTC"));
        return b;
    }

    private static String utc(Instant i) {
        return LocalDateTime.ofInstant(i, ZoneOffset.UTC).toString();
    }

    @Override
    public String createEvent(String accessToken, Event event) {
        JsonNode r =
                CalendarHttp.call(
                        "POST", graphUrl + "/me/events", accessToken, body(event), Map.of());
        if (r == null || r.path("id").asText("").isEmpty()) {
            throw new ProviderException("Événement non créé.");
        }
        return r.path("id").asText();
    }

    @Override
    public void updateEvent(String accessToken, String eventId, Event event) {
        JsonNode r =
                CalendarHttp.call(
                        "PATCH",
                        graphUrl + "/me/events/" + CalendarHttp.enc(eventId),
                        accessToken,
                        body(event),
                        Map.of());
        if (r == null) {
            throw new ProviderException("EVENT_GONE");
        }
    }

    @Override
    public void deleteEvent(String accessToken, String eventId) {
        CalendarHttp.call(
                "DELETE",
                graphUrl + "/me/events/" + CalendarHttp.enc(eventId),
                accessToken,
                null,
                Map.of());
    }

    @Override
    public List<Interval> busy(String accessToken, Instant from, Instant to) {
        String url =
                graphUrl
                        + "/me/calendarView?startDateTime="
                        + CalendarHttp.enc(utc(from))
                        + "&endDateTime="
                        + CalendarHttp.enc(utc(to))
                        + "&$select=start,end,showAs&$top=500";
        JsonNode r =
                CalendarHttp.call(
                        "GET",
                        url,
                        accessToken,
                        null,
                        Map.of("Prefer", "outlook.timezone=\"UTC\""));
        List<Interval> out = new ArrayList<>();
        if (r != null) {
            for (JsonNode ev : r.path("value")) {
                if ("free".equalsIgnoreCase(ev.path("showAs").asText())) {
                    continue;
                }
                out.add(
                        new Interval(
                                LocalDateTime.parse(
                                                trim(ev.path("start").path("dateTime").asText()))
                                        .toInstant(ZoneOffset.UTC),
                                LocalDateTime.parse(trim(ev.path("end").path("dateTime").asText()))
                                        .toInstant(ZoneOffset.UTC)));
            }
        }
        return out;
    }

    /** Graph renvoie « 2026-12-10T09:00:00.0000000 » : on garde les secondes. */
    private static String trim(String dt) {
        int dot = dt.indexOf('.');
        String t = dot > 0 ? dt.substring(0, dot) : dt;
        if (t.isEmpty()) {
            throw new ProviderException("Date illisible dans la réponse du fournisseur.");
        }
        return t;
    }
}
