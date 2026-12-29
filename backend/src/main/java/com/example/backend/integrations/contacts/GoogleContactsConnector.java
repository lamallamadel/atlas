package com.example.backend.integrations.contacts;

import com.example.backend.integrations.connections.IntegrationProvider;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Contacts Google (People API), en lecture seule : les contacts du compte et ses étiquettes. Même
 * client OAuth de la plateforme que Google Agenda ; proposé seulement quand {@code
 * atlas.contacts.enabled} est vrai (autorisation « sensible » chez Google, à faire valider avant
 * l'ouverture).
 */
@Component
public class GoogleContactsConnector implements ContactsConnector {

    static final String SCOPES = "openid email https://www.googleapis.com/auth/contacts.readonly";
    private static final String FIELDS = "names,emailAddresses,phoneNumbers,memberships,metadata";

    private final boolean enabled;
    private final String clientId;
    private final String clientSecret;
    String authUrl;
    String tokenUrl;
    String apiUrl;
    String userInfoUrl;
    String revokeUrl = "https://oauth2.googleapis.com/revoke";

    public GoogleContactsConnector(
            @Value("${atlas.contacts.enabled:false}") boolean enabled,
            @Value("${atlas.contacts.google.client-id:${atlas.calendar.google.client-id:}}")
                    String clientId,
            @Value("${atlas.contacts.google.client-secret:${atlas.calendar.google.client-secret:}}")
                    String clientSecret,
            @Value("${atlas.contacts.google.auth-url:https://accounts.google.com/o/oauth2/v2/auth}")
                    String authUrl,
            @Value("${atlas.contacts.google.token-url:https://oauth2.googleapis.com/token}")
                    String tokenUrl,
            @Value("${atlas.contacts.google.api-url:https://people.googleapis.com}") String apiUrl,
            @Value(
                            "${atlas.contacts.google.userinfo-url:https://openidconnect.googleapis.com/v1/userinfo}")
                    String userInfoUrl) {
        this.enabled = enabled;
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
        this.revokeUrl = base + "/revoke";
    }

    @Override
    public IntegrationProvider provider() {
        return IntegrationProvider.GOOGLE;
    }

    @Override
    public boolean configured() {
        return enabled && !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public List<String> requiredScopes() {
        return Arrays.stream(SCOPES.split(" ")).filter(s -> s.startsWith("https://")).toList();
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
        return authUrl + "?" + ContactsHttp.form(p);
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "authorization_code");
        p.put("code", code);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("redirect_uri", redirectUri);
        return ContactsHttp.tokens(tokenUrl, p, null);
    }

    @Override
    public Tokens refresh(String refreshToken) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "refresh_token");
        p.put("refresh_token", refreshToken);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        return ContactsHttp.tokens(tokenUrl, p, refreshToken);
    }

    @Override
    public Account account(String accessToken) {
        JsonNode me = ContactsHttp.get(userInfoUrl, accessToken);
        String email = me == null ? null : me.path("email").asText(null);
        if (email == null || email.isBlank()) {
            throw new com.example.backend.integrations.connections.IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Compte Google illisible.");
        }
        return new Account(email, email);
    }

    @Override
    public void revoke(String token) {
        // Google retire l'accès avec l'adresse de révocation ; sans effet si le jeton a expiré.
        try {
            java.net.http.HttpClient.newHttpClient()
                    .send(
                            java.net.http.HttpRequest.newBuilder(
                                            java.net.URI.create(
                                                    revokeUrl
                                                            + "?token="
                                                            + ContactsHttp.enc(token)))
                                    .timeout(java.time.Duration.ofSeconds(10))
                                    .POST(java.net.http.HttpRequest.BodyPublishers.noBody())
                                    .build(),
                            java.net.http.HttpResponse.BodyHandlers.discarding());
        } catch (java.io.IOException e) {
            // au mieux
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public Book book(String accessToken) {
        List<Group> groups = new ArrayList<>();
        String token = null;
        do {
            JsonNode r =
                    ContactsHttp.get(
                            apiUrl
                                    + "/v1/contactGroups?pageSize=1000&groupFields=name,groupType"
                                    + (token == null
                                            ? ""
                                            : "&pageToken=" + ContactsHttp.enc(token)),
                            accessToken);
            if (r == null) break;
            for (JsonNode g : r.path("contactGroups")) {
                // Les groupes du système (« myContacts », « starred »…) ne sont pas proposés.
                if ("USER_CONTACT_GROUP".equals(g.path("groupType").asText())) {
                    groups.add(
                            new Group(
                                    g.path("resourceName").asText(),
                                    g.path("formattedName").asText(g.path("name").asText(""))));
                }
            }
            token = blankToNull(r.path("nextPageToken").asText(null));
        } while (token != null);

        List<Person> people = new ArrayList<>();
        boolean truncated = false;
        token = null;
        do {
            JsonNode r =
                    ContactsHttp.get(
                            apiUrl
                                    + "/v1/people/me/connections?pageSize=1000&personFields="
                                    + FIELDS
                                    + (token == null
                                            ? ""
                                            : "&pageToken=" + ContactsHttp.enc(token)),
                            accessToken);
            if (r == null) break;
            for (JsonNode p : r.path("connections")) {
                if (people.size() >= MAX_PEOPLE) {
                    truncated = true;
                    break;
                }
                people.add(person(p));
            }
            token = truncated ? null : blankToNull(r.path("nextPageToken").asText(null));
        } while (token != null);
        return new Book(groups, people, truncated);
    }

    static Person person(JsonNode p) {
        JsonNode name = p.path("names").path(0);
        List<String> phones = new ArrayList<>();
        for (JsonNode n : p.path("phoneNumbers")) {
            String v = n.path("canonicalForm").asText(n.path("value").asText(""));
            if (!v.isBlank()) phones.add(v.strip());
        }
        List<String> emails = new ArrayList<>();
        for (JsonNode e : p.path("emailAddresses")) {
            String v = e.path("value").asText("");
            if (!v.isBlank()) emails.add(v.strip());
        }
        Set<String> groups = new LinkedHashSet<>();
        for (JsonNode m : p.path("memberships")) {
            String g = m.path("contactGroupMembership").path("contactGroupResourceName").asText("");
            if (!g.isBlank()) groups.add(g);
        }
        Instant updated = null;
        for (JsonNode s : p.path("metadata").path("sources")) {
            Instant t = instant(s.path("updateTime").asText(null));
            if (t != null && (updated == null || t.isAfter(updated))) updated = t;
        }
        return new Person(
                p.path("resourceName").asText(),
                blankToNull(name.path("displayName").asText(null)),
                blankToNull(name.path("givenName").asText(null)),
                blankToNull(name.path("familyName").asText(null)),
                phones,
                emails,
                groups,
                updated);
    }

    static Instant instant(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return java.time.OffsetDateTime.parse(s).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
