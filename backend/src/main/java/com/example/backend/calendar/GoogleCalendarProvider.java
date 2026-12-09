package com.example.backend.calendar;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Google Agenda : OAuth (accès hors ligne), événements de l'agenda principal, « freeBusy ». */
@Component
public class GoogleCalendarProvider implements CalendarProvider {

    static final String SCOPES =
            "openid email https://www.googleapis.com/auth/calendar.events"
                    + " https://www.googleapis.com/auth/calendar.freebusy";

    private final String clientId;
    private final String clientSecret;
    String authUrl;
    String tokenUrl;
    String apiUrl;
    String userInfoUrl;

    public GoogleCalendarProvider(
            @Value("${atlas.calendar.google.client-id:}") String clientId,
            @Value("${atlas.calendar.google.client-secret:}") String clientSecret,
            @Value("${atlas.calendar.google.auth-url:https://accounts.google.com/o/oauth2/v2/auth}")
                    String authUrl,
            @Value("${atlas.calendar.google.token-url:https://oauth2.googleapis.com/token}")
                    String tokenUrl,
            @Value("${atlas.calendar.google.api-url:https://www.googleapis.com}") String apiUrl,
            @Value(
                            "${atlas.calendar.google.userinfo-url:https://openidconnect.googleapis.com/v1/userinfo}")
                    String userInfoUrl) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.authUrl = authUrl;
        this.tokenUrl = tokenUrl;
        this.apiUrl = apiUrl;
        this.userInfoUrl = userInfoUrl;
    }

    /** Pour les tests : faux serveur Google. */
    void pointTo(String base) {
        this.tokenUrl = base + "/token";
        this.apiUrl = base;
        this.userInfoUrl = base + "/userinfo";
    }

    @Override
    public String id() {
        return GOOGLE;
    }

    @Override
    public boolean configured() {
        return !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public String authorizationUrl(String state, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("client_id", clientId);
        p.put("redirect_uri", redirectUri);
        p.put("response_type", "code");
        p.put("scope", SCOPES);
        p.put("access_type", "offline");
        p.put("prompt", "consent");
        p.put("state", state);
        return authUrl + "?" + CalendarHttp.form(p);
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "authorization_code");
        p.put("code", code);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("redirect_uri", redirectUri);
        return tokens(CalendarHttp.postForm(tokenUrl, p), null);
    }

    @Override
    public Tokens refresh(String refreshToken) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "refresh_token");
        p.put("refresh_token", refreshToken);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        return tokens(CalendarHttp.postForm(tokenUrl, p), refreshToken);
    }

    static Tokens tokens(JsonNode r, String previousRefresh) {
        if (r == null || r.path("access_token").asText("").isEmpty()) {
            throw new ProviderException("Jeton d'accès absent de la réponse.");
        }
        String refresh = r.path("refresh_token").asText("");
        return new Tokens(
                r.path("access_token").asText(),
                refresh.isEmpty() ? previousRefresh : refresh,
                r.path("expires_in").asLong(3600));
    }

    /** Date RFC 3339 (« Z » ou décalage, secondes facultatives). */
    static Instant instant(String s) {
        try {
            return java.time.OffsetDateTime.parse(s).toInstant();
        } catch (java.time.format.DateTimeParseException e) {
            throw new ProviderException("Date illisible dans la réponse du fournisseur.");
        }
    }

    @Override
    public String accountEmail(String accessToken) {
        JsonNode me = CalendarHttp.call("GET", userInfoUrl, accessToken, null, Map.of());
        return me == null ? null : me.path("email").asText(null);
    }

    private static Map<String, Object> body(Event e) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("summary", e.title());
        b.put("description", e.description());
        if (e.location() != null) {
            b.put("location", e.location());
        }
        b.put("start", Map.of("dateTime", e.start().toString(), "timeZone", "UTC"));
        b.put("end", Map.of("dateTime", e.end().toString(), "timeZone", "UTC"));
        return b;
    }

    private String events() {
        return apiUrl + "/calendar/v3/calendars/primary/events";
    }

    @Override
    public String createEvent(String accessToken, Event event) {
        JsonNode r = CalendarHttp.call("POST", events(), accessToken, body(event), Map.of());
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
                        events() + "/" + CalendarHttp.enc(eventId),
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
                "DELETE", events() + "/" + CalendarHttp.enc(eventId), accessToken, null, Map.of());
    }

    @Override
    public List<Interval> busy(String accessToken, Instant from, Instant to) {
        Map<String, Object> q =
                Map.of(
                        "timeMin",
                        from.toString(),
                        "timeMax",
                        to.toString(),
                        "items",
                        List.of(Map.of("id", "primary")));
        JsonNode r =
                CalendarHttp.call(
                        "POST", apiUrl + "/calendar/v3/freeBusy", accessToken, q, Map.of());
        List<Interval> out = new ArrayList<>();
        if (r != null) {
            for (JsonNode b : r.path("calendars").path("primary").path("busy")) {
                out.add(
                        new Interval(
                                instant(b.path("start").asText()),
                                instant(b.path("end").asText())));
            }
        }
        return out;
    }
}
