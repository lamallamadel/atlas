package com.example.backend.integrations.mail;

import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.connections.IntegrationTransientException;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Gmail (API Gmail), sans SDK : lecture de la boîte et, au lot 2, envoi. Même client OAuth de la
 * plateforme que Google Agenda ; proposé seulement quand {@code atlas.mail.enabled} est vrai. La
 * lecture est une autorisation « restreinte » chez Google : vérification de l'application et audit
 * CASA avant l'ouverture, testeurs inscrits d'ici là (EX-MEL-014).
 */
@Component
public class GoogleMailConnector implements MailConnector {

    static final String READ = "https://www.googleapis.com/auth/gmail.readonly";
    static final String SEND = "https://www.googleapis.com/auth/gmail.send";
    static final String SCOPES = "openid email " + READ + " " + SEND;
    private static final String METADATA =
            "format=metadata&metadataHeaders=From&metadataHeaders=To&metadataHeaders=Cc"
                    + "&metadataHeaders=Subject&metadataHeaders=Message-ID"
                    + "&metadataHeaders=In-Reply-To&metadataHeaders=References";

    private final boolean enabled;
    private final String clientId;
    private final String clientSecret;
    String authUrl;
    String tokenUrl;
    String apiUrl;
    String userInfoUrl;
    String revokeUrl = "https://oauth2.googleapis.com/revoke";

    public GoogleMailConnector(
            @Value("${atlas.mail.enabled:false}") boolean enabled,
            @Value("${atlas.mail.google.client-id:${atlas.calendar.google.client-id:}}")
                    String clientId,
            @Value("${atlas.mail.google.client-secret:${atlas.calendar.google.client-secret:}}")
                    String clientSecret,
            @Value("${atlas.mail.google.auth-url:https://accounts.google.com/o/oauth2/v2/auth}")
                    String authUrl,
            @Value("${atlas.mail.google.token-url:https://oauth2.googleapis.com/token}")
                    String tokenUrl,
            @Value("${atlas.mail.google.api-url:https://gmail.googleapis.com}") String apiUrl,
            @Value(
                            "${atlas.mail.google.userinfo-url:https://openidconnect.googleapis.com/v1/userinfo}")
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
        return List.of(READ, SEND);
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
        return authUrl + "?" + MailHttp.form(p);
    }

    @Override
    public Tokens exchange(String code, String redirectUri) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "authorization_code");
        p.put("code", code);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        p.put("redirect_uri", redirectUri);
        return MailHttp.tokens(tokenUrl, p, null);
    }

    @Override
    public Tokens refresh(String refreshToken) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("grant_type", "refresh_token");
        p.put("refresh_token", refreshToken);
        p.put("client_id", clientId);
        p.put("client_secret", clientSecret);
        return MailHttp.tokens(tokenUrl, p, refreshToken);
    }

    @Override
    public Account account(String accessToken) {
        JsonNode me = MailHttp.get(userInfoUrl, accessToken);
        String email = me.path("email").asText("");
        if (email.isBlank()) {
            throw new IntegrationTransientException(
                    "UNEXPECTED_RESPONSE", "Compte Google illisible.");
        }
        return new Account(email, email);
    }

    @Override
    public void revoke(String token) {
        try {
            java.net.http.HttpClient.newHttpClient()
                    .send(
                            java.net.http.HttpRequest.newBuilder(
                                            java.net.URI.create(
                                                    revokeUrl + "?token=" + MailHttp.enc(token)))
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

    private String users() {
        return apiUrl + "/gmail/v1/users/me";
    }

    @Override
    public Batch initial(String accessToken, Instant since, String page, int max) {
        String url =
                users()
                        + "/messages?maxResults="
                        + Math.min(max, 100)
                        + "&q="
                        + MailHttp.enc("after:" + since.getEpochSecond())
                        + (page == null ? "" : "&pageToken=" + MailHttp.enc(page));
        JsonNode r = MailHttp.get(url, accessToken);
        List<Header> headers = new ArrayList<>();
        for (JsonNode m : r.path("messages")) {
            Header h = metadata(accessToken, m.path("id").asText());
            if (h != null) headers.add(h);
        }
        String next = blankToNull(r.path("nextPageToken").asText(null));
        Integer estimate =
                r.has("resultSizeEstimate") ? r.path("resultSizeEstimate").asInt() : null;
        return new Batch(headers, next, next == null, estimate, false);
    }

    @Override
    public String liveCursor(String accessToken) {
        return MailHttp.get(users() + "/profile", accessToken).path("historyId").asText(null);
    }

    /** Curseur « historyId » ou « historyId|page » quand un passage s'est arrêté en route. */
    @Override
    public Batch changes(String accessToken, String cursor, int max) {
        String[] parts = cursor.split("\\|", 2);
        String start = parts[0];
        String page = parts.length > 1 ? parts[1] : null;
        List<Header> headers = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        String latest = start;
        while (true) {
            JsonNode r;
            try {
                r =
                        MailHttp.get(
                                users()
                                        + "/history?historyTypes=messageAdded&maxResults=100"
                                        + "&startHistoryId="
                                        + MailHttp.enc(start)
                                        + (page == null ? "" : "&pageToken=" + MailHttp.enc(page)),
                                accessToken);
            } catch (MailHttp.Gone e) {
                // Historique trop ancien chez Google : la lecture reprend depuis une date.
                return Batch.expiredCursor();
            }
            latest = r.path("historyId").asText(latest);
            for (JsonNode h : r.path("history")) {
                for (JsonNode added : h.path("messagesAdded")) {
                    String id = added.path("message").path("id").asText("");
                    if (id.isEmpty() || !seen.add(id)) continue;
                    Header header = metadata(accessToken, id);
                    if (header != null) headers.add(header);
                }
            }
            page = blankToNull(r.path("nextPageToken").asText(null));
            if (page == null) {
                return new Batch(headers, latest, true, null, false);
            }
            if (headers.size() >= max) {
                return new Batch(headers, start + "|" + page, false, null, false);
            }
        }
    }

    private Header metadata(String accessToken, String id) {
        try {
            return header(
                    MailHttp.get(
                            users() + "/messages/" + MailHttp.enc(id) + "?" + METADATA,
                            accessToken));
        } catch (MailHttp.Gone e) {
            return null; // effacé entre la liste et la lecture
        }
    }

    static Header header(JsonNode m) {
        Map<String, String> h = new java.util.HashMap<>();
        for (JsonNode x : m.path("payload").path("headers")) {
            h.putIfAbsent(
                    x.path("name").asText("").toLowerCase(Locale.ROOT), x.path("value").asText(""));
        }
        java.util.Set<String> labels = new java.util.HashSet<>();
        m.path("labelIds").forEach(l -> labels.add(l.asText()));
        String id = m.path("id").asText();
        String messageId =
                MailText.messageIds(h.get("message-id")).stream().findFirst().orElse(null);
        long ms = m.path("internalDate").asLong(0);
        return new Header(
                id,
                blankToNull(m.path("threadId").asText(null)),
                messageId != null ? messageId : "gmail:" + id,
                MailText.address(h.get("from")),
                MailText.addresses(h.get("to")),
                MailText.addresses(h.get("cc")),
                blankToNull(h.get("subject")),
                ms > 0 ? Instant.ofEpochMilli(ms) : Instant.now(),
                MailText.messageIds(h.get("in-reply-to"), h.get("references")),
                labels.contains("DRAFT")
                        || labels.contains("SPAM")
                        || labels.contains("TRASH")
                        || labels.contains("CHAT"),
                false,
                labels.contains("SENT"));
    }

    @Override
    public Body body(String accessToken, String id) {
        JsonNode m =
                MailHttp.get(
                        users() + "/messages/" + MailHttp.enc(id) + "?format=full", accessToken);
        StringBuilder plain = new StringBuilder();
        StringBuilder html = new StringBuilder();
        List<Attachment> attachments = new ArrayList<>();
        walk(m.path("payload"), plain, html, attachments);
        String text =
                plain.length() > 0
                        ? MailText.tidy(plain.toString())
                        : MailText.fromHtml(html.toString());
        return new Body(MailText.cut(text, MailText.MAX_TEXT), attachments);
    }

    private static void walk(
            JsonNode part, StringBuilder plain, StringBuilder html, List<Attachment> attachments) {
        String type = part.path("mimeType").asText("").toLowerCase(Locale.ROOT);
        String filename = part.path("filename").asText("");
        JsonNode body = part.path("body");
        if (!filename.isBlank() && body.has("attachmentId")) {
            attachments.add(
                    new Attachment(
                            body.path("attachmentId").asText(),
                            MailText.cut(filename, 255),
                            type,
                            body.path("size").asLong(0)));
        } else if (type.equals("text/plain") && body.has("data")) {
            plain.append(decode(body.path("data").asText())).append('\n');
        } else if (type.equals("text/html") && body.has("data")) {
            html.append(decode(body.path("data").asText())).append('\n');
        }
        for (JsonNode child : part.path("parts")) {
            walk(child, plain, html, attachments);
        }
    }

    private static String decode(String data) {
        try {
            return new String(
                    Base64.getUrlDecoder().decode(data.replace("=", "")), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    @Override
    public List<Header> search(String accessToken, String query, int max) {
        JsonNode r =
                MailHttp.get(
                        users()
                                + "/messages?maxResults="
                                + Math.min(max, 50)
                                + "&q="
                                + MailHttp.enc(query),
                        accessToken);
        List<Header> out = new ArrayList<>();
        for (JsonNode m : r.path("messages")) {
            Header h = metadata(accessToken, m.path("id").asText());
            if (h != null) out.add(h);
        }
        return out;
    }

    @Override
    public List<Header> thread(String accessToken, String threadId) {
        JsonNode r;
        try {
            r =
                    MailHttp.get(
                            users() + "/threads/" + MailHttp.enc(threadId) + "?" + METADATA,
                            accessToken);
        } catch (MailHttp.Gone e) {
            return List.of();
        }
        List<Header> out = new ArrayList<>();
        for (JsonNode m : r.path("messages")) {
            out.add(header(m));
        }
        return out;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
