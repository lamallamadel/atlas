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
                    + " https://www.googleapis.com/auth/calendar.freebusy"
                    // Liste des agendas du compte, pour choisir où écrire (SF-16, EX-AGD-010).
                    + " https://www.googleapis.com/auth/calendar.calendarlist.readonly";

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

    static Map<String, Object> body(Event e) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("summary", e.title());
        b.put("description", e.description());
        if (e.location() != null) {
            b.put("location", e.location());
        }
        b.put("start", Map.of("dateTime", e.start().toString(), "timeZone", "UTC"));
        b.put("end", Map.of("dateTime", e.end().toString(), "timeZone", "UTC"));
        // Toujours envoyé : une liste vide retire un client qui n'est plus invité (R-AGD-04).
        b.put("attendees", e.attendees().stream().map(a -> Map.of("email", a)).toList());
        if (e.wantsConference()) {
            b.put(
                    "conferenceData",
                    Map.of(
                            "createRequest",
                            Map.of(
                                    "requestId",
                                    java.util.UUID.randomUUID().toString(),
                                    "conferenceSolutionKey",
                                    Map.of("type", "hangoutsMeet"))));
        } else if (!e.remote()) {
            // Plus à distance : le lien Meet est retiré.
            b.put("conferenceData", null);
        }
        return b;
    }

    private String events(String calendarId) {
        return apiUrl
                + "/calendar/v3/calendars/"
                + CalendarHttp.enc(calendarId == null ? "primary" : calendarId)
                + "/events";
    }

    /** Lien Meet et invitations par Google (le client invité reçoit l'e-mail de Google). */
    private static final String WRITE = "?conferenceDataVersion=1&sendUpdates=all";

    private static String meet(JsonNode r) {
        String link = r.path("hangoutLink").asText("");
        if (link.isEmpty()) {
            for (JsonNode p : r.path("conferenceData").path("entryPoints")) {
                if ("video".equals(p.path("entryPointType").asText())) {
                    link = p.path("uri").asText("");
                }
            }
        }
        return link.isEmpty() ? null : link;
    }

    private static Pushed pushed(JsonNode r) {
        return new Pushed(r.path("id").asText(), r.path("etag").asText(null), meet(r));
    }

    @Override
    public Pushed createEvent(String accessToken, String calendarId, Event event) {
        JsonNode r =
                CalendarHttp.call(
                        "POST", events(calendarId) + WRITE, accessToken, body(event), Map.of());
        if (r == null || r.path("id").asText("").isEmpty()) {
            throw new ProviderException("Événement non créé.");
        }
        return pushed(r);
    }

    @Override
    public Pushed updateEvent(String accessToken, String calendarId, String eventId, Event event) {
        JsonNode r =
                CalendarHttp.call(
                        "PATCH",
                        events(calendarId) + "/" + CalendarHttp.enc(eventId) + WRITE,
                        accessToken,
                        body(event),
                        Map.of());
        // Supprimé (404, 410) ou annulé dans l'agenda : à recréer.
        if (r == null || "cancelled".equals(r.path("status").asText())) {
            throw new ProviderException("EVENT_GONE");
        }
        return new Pushed(eventId, r.path("etag").asText(null), meet(r));
    }

    @Override
    public void deleteEvent(String accessToken, String calendarId, String eventId) {
        CalendarHttp.call(
                "DELETE",
                events(calendarId) + "/" + CalendarHttp.enc(eventId) + "?sendUpdates=all",
                accessToken,
                null,
                Map.of());
    }

    @Override
    public java.util.Optional<Remote> event(String accessToken, String calendarId, String eventId) {
        JsonNode r =
                CalendarHttp.call(
                        "GET",
                        events(calendarId)
                                + "/"
                                + CalendarHttp.enc(eventId)
                                + "?fields=etag,status,start,end,hangoutLink,conferenceData",
                        accessToken,
                        null,
                        Map.of());
        if (r == null) {
            return java.util.Optional.empty();
        }
        // Événement « journée entière » : pas d'heure à reprendre.
        String start = r.path("start").path("dateTime").asText("");
        String end = r.path("end").path("dateTime").asText("");
        return java.util.Optional.of(
                new Remote(
                        r.path("etag").asText(null),
                        start.isEmpty() ? null : instant(start),
                        end.isEmpty() ? null : instant(end),
                        "cancelled".equals(r.path("status").asText()),
                        meet(r)));
    }

    @Override
    public List<Choice> calendars(String accessToken) {
        JsonNode r =
                CalendarHttp.call(
                        "GET",
                        apiUrl + "/calendar/v3/users/me/calendarList?minAccessRole=writer",
                        accessToken,
                        null,
                        Map.of());
        List<Choice> out = new ArrayList<>();
        if (r != null) {
            for (JsonNode c : r.path("items")) {
                String name = c.path("summaryOverride").asText("");
                if (name.isEmpty()) {
                    name = c.path("summary").asText(c.path("id").asText());
                }
                boolean primary = c.path("primary").asBoolean(false);
                Choice choice = new Choice(c.path("id").asText(), name, primary);
                if (primary) {
                    out.add(0, choice);
                } else {
                    out.add(choice);
                }
            }
        }
        return out;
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
