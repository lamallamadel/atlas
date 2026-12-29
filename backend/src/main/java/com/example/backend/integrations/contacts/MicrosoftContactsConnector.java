package com.example.backend.integrations.contacts;

import com.example.backend.integrations.connections.IntegrationProvider;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Contacts Outlook (Microsoft Graph), en lecture seule : le dossier de contacts par défaut et les
 * dossiers du membre, qui font les groupes. Même client OAuth de la plateforme que l'agenda Outlook
 * ; proposé seulement quand {@code atlas.contacts.enabled} est vrai.
 */
@Component
public class MicrosoftContactsConnector implements ContactsConnector {

    static final String SCOPES = "offline_access User.Read Contacts.Read";
    private static final String SELECT =
            "$top=500&$select=id,displayName,givenName,surname,emailAddresses,mobilePhone,"
                    + "homePhones,businessPhones,lastModifiedDateTime";

    private final boolean enabled;
    private final String clientId;
    private final String clientSecret;
    private String authority;
    private String graphUrl;

    public MicrosoftContactsConnector(
            @Value("${atlas.contacts.enabled:false}") boolean enabled,
            @Value("${atlas.contacts.microsoft.client-id:${atlas.calendar.microsoft.client-id:}}")
                    String clientId,
            @Value(
                            "${atlas.contacts.microsoft.client-secret:${atlas.calendar.microsoft.client-secret:}}")
                    String clientSecret,
            @Value("${atlas.calendar.microsoft.tenant:common}") String tenant,
            @Value("${atlas.calendar.microsoft.login-url:https://login.microsoftonline.com}")
                    String loginUrl,
            @Value("${atlas.calendar.microsoft.graph-url:https://graph.microsoft.com/v1.0}")
                    String graphUrl) {
        this.enabled = enabled;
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
    public IntegrationProvider provider() {
        return IntegrationProvider.MICROSOFT;
    }

    @Override
    public boolean configured() {
        return enabled && !clientId.isBlank() && !clientSecret.isBlank();
    }

    @Override
    public List<String> requiredScopes() {
        return List.of("Contacts.Read");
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
        return authority + "/authorize?" + ContactsHttp.form(p);
    }

    private Tokens token(Map<String, String> p, String old) {
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("scope", SCOPES);
        Tokens t = ContactsHttp.tokens(authority + "/token", p, old);
        // Microsoft écrit parfois les autorisations avec l'adresse de Graph devant.
        String granted = t.grantedScopes().replace("https://graph.microsoft.com/", "");
        return new Tokens(t.accessToken(), t.refreshToken(), t.expiresInSeconds(), granted);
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
    public Account account(String accessToken) {
        JsonNode me = ContactsHttp.get(graphUrl + "/me", accessToken);
        String mail = me == null ? "" : me.path("mail").asText("");
        if (mail.isBlank() && me != null) {
            mail = me.path("userPrincipalName").asText("");
        }
        if (mail.isBlank()) {
            throw new com.example.backend.integrations.connections.IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Compte Microsoft illisible.");
        }
        return new Account(mail, mail);
    }

    @Override
    public Book book(String accessToken) {
        List<Group> groups = new ArrayList<>();
        String next = graphUrl + "/me/contactFolders?$top=100&$select=id,displayName";
        while (next != null) {
            JsonNode r = ContactsHttp.get(next, accessToken);
            if (r == null) break;
            for (JsonNode f : r.path("value")) {
                groups.add(new Group(f.path("id").asText(), f.path("displayName").asText("")));
            }
            next = nextLink(r, graphUrl);
        }
        Map<String, Person> people = new LinkedHashMap<>();
        boolean truncated = read(graphUrl + "/me/contacts?" + SELECT, null, accessToken, people);
        for (Group g : groups) {
            if (truncated) break;
            truncated =
                    read(
                            graphUrl
                                    + "/me/contactFolders/"
                                    + ContactsHttp.enc(g.id())
                                    + "/contacts?"
                                    + SELECT,
                            g.id(),
                            accessToken,
                            people);
        }
        return new Book(groups, new ArrayList<>(people.values()), truncated);
    }

    /** Lit un dossier ; vrai quand le plafond est atteint. */
    private boolean read(String first, String folder, String accessToken, Map<String, Person> out) {
        String next = first;
        while (next != null) {
            JsonNode r = ContactsHttp.get(next, accessToken);
            if (r == null) return false;
            for (JsonNode c : r.path("value")) {
                if (out.size() >= MAX_PEOPLE) return true;
                Person p = person(c, folder);
                out.merge(
                        p.id(),
                        p,
                        (a, b) -> {
                            Set<String> g = new LinkedHashSet<>(a.groups());
                            g.addAll(b.groups());
                            return new Person(
                                    a.id(),
                                    a.name(),
                                    a.firstName(),
                                    a.lastName(),
                                    a.phones(),
                                    a.emails(),
                                    g,
                                    a.updatedAt());
                        });
            }
            next = nextLink(r, graphUrl);
        }
        return false;
    }

    static Person person(JsonNode c, String folder) {
        List<String> phones = new ArrayList<>();
        add(phones, c.path("mobilePhone").asText(""));
        for (JsonNode p : c.path("businessPhones")) add(phones, p.asText(""));
        for (JsonNode p : c.path("homePhones")) add(phones, p.asText(""));
        List<String> emails = new ArrayList<>();
        for (JsonNode e : c.path("emailAddresses")) add(emails, e.path("address").asText(""));
        return new Person(
                c.path("id").asText(),
                blankToNull(c.path("displayName").asText(null)),
                blankToNull(c.path("givenName").asText(null)),
                blankToNull(c.path("surname").asText(null)),
                phones,
                emails,
                folder == null ? Set.of() : Set.of(folder),
                GoogleContactsConnector.instant(c.path("lastModifiedDateTime").asText(null)));
    }

    private static void add(List<String> list, String v) {
        if (v != null && !v.isBlank() && !list.contains(v.strip())) list.add(v.strip());
    }

    /** Page suivante, seulement chez Graph : le jeton ne part jamais vers une autre adresse. */
    static String nextLink(JsonNode r, String graphUrl) {
        String n = r.path("@odata.nextLink").asText("");
        return n.isBlank() || !n.startsWith(graphUrl + "/") ? null : n;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
