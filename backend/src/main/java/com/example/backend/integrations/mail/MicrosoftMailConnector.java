package com.example.backend.integrations.mail;

import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.connections.IntegrationTransientException;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Outlook (Microsoft Graph), sans SDK : lecture de la boîte et, au lot 2, envoi. Même client OAuth
 * de la plateforme que l'agenda Outlook ; proposé seulement quand {@code atlas.mail.enabled} est
 * vrai. Les liens de page de Graph ne sont suivis que sous l'adresse de Graph.
 */
@Component
public class MicrosoftMailConnector implements MailConnector {

    static final String SCOPES = "offline_access User.Read Mail.Read Mail.Send";
    static final String FIELDS =
            "id,conversationId,internetMessageId,from,toRecipients,ccRecipients,subject,"
                    + "receivedDateTime,isDraft,sensitivity";

    private final boolean enabled;
    private final String clientId;
    private final String clientSecret;
    private String authority;
    private String graphUrl;

    public MicrosoftMailConnector(
            @Value("${atlas.mail.enabled:false}") boolean enabled,
            @Value("${atlas.mail.microsoft.client-id:${atlas.calendar.microsoft.client-id:}}")
                    String clientId,
            @Value(
                            "${atlas.mail.microsoft.client-secret:${atlas.calendar.microsoft.client-secret:}}")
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
        return List.of("Mail.Read", "Mail.Send");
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
        return authority + "/authorize?" + MailHttp.form(p);
    }

    private Tokens token(Map<String, String> p, String old) {
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("scope", SCOPES);
        Tokens t = MailHttp.tokens(authority + "/token", p, old);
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
        JsonNode me = MailHttp.get(graphUrl + "/me", accessToken);
        String mail = me.path("mail").asText("");
        if (mail.isBlank()) {
            mail = me.path("userPrincipalName").asText("");
        }
        if (mail.isBlank()) {
            throw new IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Compte Microsoft illisible.");
        }
        return new Account(mail, mail);
    }

    private String since(Instant from, int max) {
        return graphUrl
                + "/me/messages?$filter="
                + MailHttp.enc("receivedDateTime ge " + from.toString())
                + "&$orderby="
                + MailHttp.enc("receivedDateTime asc")
                + "&$top="
                + Math.min(max, 100)
                + "&$select="
                + FIELDS;
    }

    /** Lien de page suivi seulement s'il reste sous l'adresse de Graph. */
    private String nextLink(JsonNode r) {
        String next = r.path("@odata.nextLink").asText("");
        return !next.isEmpty() && next.startsWith(graphUrl + "/") ? next : null;
    }

    @Override
    public Batch initial(String accessToken, Instant since, String page, int max) {
        String url = page != null && page.startsWith(graphUrl + "/") ? page : since(since, max);
        JsonNode r = MailHttp.get(url, accessToken);
        List<Header> headers = new ArrayList<>();
        r.path("value").forEach(m -> headers.add(header(m)));
        String next = nextLink(r);
        return new Batch(headers, next, next == null, null, false);
    }

    @Override
    public String liveCursor(String accessToken) {
        return Instant.now().minusSeconds(60).toString();
    }

    /** Curseur : date de réception du dernier e-mail lu. */
    @Override
    public Batch changes(String accessToken, String cursor, int max) {
        Instant from;
        try {
            from = Instant.parse(cursor);
        } catch (DateTimeParseException e) {
            return Batch.expiredCursor();
        }
        String url = since(from, max);
        List<Header> headers = new ArrayList<>();
        Instant latest = from;
        while (url != null) {
            JsonNode r = MailHttp.get(url, accessToken);
            for (JsonNode m : r.path("value")) {
                Header h = header(m);
                headers.add(h);
                if (h.at().isAfter(latest)) latest = h.at();
            }
            url = nextLink(r);
            if (url != null && headers.size() >= max) {
                return new Batch(headers, latest.toString(), false, null, false);
            }
        }
        return new Batch(headers, latest.toString(), true, null, false);
    }

    static Header header(JsonNode m) {
        String id = m.path("id").asText();
        String key = m.path("internetMessageId").asText("");
        String sensitivity = m.path("sensitivity").asText("normal").toLowerCase(Locale.ROOT);
        Instant at;
        try {
            at = Instant.parse(m.path("receivedDateTime").asText());
        } catch (DateTimeParseException e) {
            at = Instant.now();
        }
        return new Header(
                id,
                blank(m.path("conversationId").asText(null)),
                key.isBlank() ? "outlook:" + id : key.strip(),
                address(m.path("from")),
                addresses(m.path("toRecipients")),
                addresses(m.path("ccRecipients")),
                blank(m.path("subject").asText(null)),
                at,
                List.of(),
                m.path("isDraft").asBoolean(false),
                sensitivity.equals("private") || sensitivity.equals("confidential"),
                false);
    }

    private static String address(JsonNode recipient) {
        String a = recipient.path("emailAddress").path("address").asText("");
        return a.isBlank() ? null : a.strip().toLowerCase(Locale.ROOT);
    }

    private static List<String> addresses(JsonNode recipients) {
        List<String> out = new ArrayList<>();
        for (JsonNode r : recipients) {
            String a = address(r);
            if (a != null && !out.contains(a)) out.add(a);
        }
        return out;
    }

    @Override
    public Body body(String accessToken, String id) {
        String base = graphUrl + "/me/messages/" + MailHttp.enc(id);
        JsonNode m =
                MailHttp.get(
                        base + "?$select=body",
                        accessToken,
                        "Prefer",
                        "outlook.body-content-type=\"text\"");
        JsonNode body = m.path("body");
        String content = body.path("content").asText("");
        String text =
                "html".equalsIgnoreCase(body.path("contentType").asText(""))
                        ? MailText.fromHtml(content)
                        : MailText.tidy(content);
        List<Attachment> attachments = new ArrayList<>();
        JsonNode a =
                MailHttp.get(base + "/attachments?$select=id,name,contentType,size", accessToken);
        for (JsonNode x : a.path("value")) {
            attachments.add(
                    new Attachment(
                            x.path("id").asText(),
                            MailText.cut(x.path("name").asText(""), 255),
                            x.path("contentType").asText(""),
                            x.path("size").asLong(0)));
        }
        return new Body(MailText.cut(text, MailText.MAX_TEXT), attachments);
    }

    @Override
    public List<Header> search(String accessToken, String query, int max) {
        String q = query.replace("\"", " ").strip();
        JsonNode r =
                MailHttp.get(
                        graphUrl
                                + "/me/messages?$search="
                                + MailHttp.enc("\"" + q + "\"")
                                + "&$top="
                                + Math.min(max, 50)
                                + "&$select="
                                + FIELDS,
                        accessToken);
        List<Header> out = new ArrayList<>();
        r.path("value").forEach(m -> out.add(header(m)));
        return out;
    }

    @Override
    public List<Header> thread(String accessToken, String threadId) {
        String url =
                graphUrl
                        + "/me/messages?$filter="
                        + MailHttp.enc("conversationId eq '" + threadId.replace("'", "''") + "'")
                        + "&$top=100&$select="
                        + FIELDS;
        List<Header> out = new ArrayList<>();
        while (url != null && out.size() < 500) {
            JsonNode r = MailHttp.get(url, accessToken);
            r.path("value").forEach(m -> out.add(header(m)));
            url = nextLink(r);
        }
        return out;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
