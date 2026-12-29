package com.example.backend.integrations.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Connecteur Outlook contre un faux Graph, et lecture des en-têtes et du texte : adresses, e-mails
 * privés ou confidentiels, pages suivies sous Graph seulement, HTML ramené à du texte.
 */
class MailConnectorsTest {

    private HttpServer fake;
    private String base;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private MicrosoftMailConnector outlook;

    @BeforeEach
    void start() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        base = "http://127.0.0.1:" + fake.getAddress().getPort();
        outlook = new MicrosoftMailConnector(true, "id", "secret", "common", base, base + "/graph");
        outlook.pointTo(base);
    }

    @AfterEach
    void stop() {
        fake.stop(0);
    }

    private static String message(String id, String from, String sensitivity, String at) {
        return ("{\"id\":\"%s\",\"conversationId\":\"conv-1\",\"internetMessageId\":\"<%s@x>\","
                        + "\"from\":{\"emailAddress\":{\"address\":\"%s\"}},"
                        + "\"toRecipients\":[{\"emailAddress\":{\"address\":\"Agent@Agence.ma\"}}],"
                        + "\"ccRecipients\":[],\"subject\":\"Visite\",\"receivedDateTime\":\"%s\","
                        + "\"isDraft\":false,\"sensitivity\":\"%s\"}")
                .formatted(id, id, from, at, sensitivity);
    }

    private void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        String query =
                x.getRequestURI().getRawQuery() == null
                        ? ""
                        : URLDecoder.decode(
                                x.getRequestURI().getRawQuery(), StandardCharsets.UTF_8);
        calls.add(x.getRequestMethod() + " " + path + "?" + query);
        String out;
        if (path.equals("/graph/me/messages") && query.contains("page=2")) {
            out =
                    "{\"value\":["
                            + message("o3", "c@client.ma", "normal", "2026-12-20T10:00:00Z")
                            + "]}";
        } else if (path.equals("/graph/me/messages")) {
            out =
                    "{\"value\":["
                            + message("o1", "Client@Client.ma", "normal", "2026-12-18T10:00:00Z")
                            + ","
                            + message(
                                    "o2", "medecin@clinique.ma", "private", "2026-12-19T10:00:00Z")
                            + "],\"@odata.nextLink\":\""
                            + base
                            + "/graph/me/messages?page=2\"}";
        } else if (path.equals("/graph/me/messages/o1")) {
            out =
                    "{\"body\":{\"contentType\":\"html\",\"content\":\"<p>Bonjour&nbsp;Salma</p><script>x()</script><div>Samedi ?</div>\"}}";
        } else if (path.equals("/graph/me/messages/o1/attachments")) {
            out =
                    "{\"value\":[{\"id\":\"a1\",\"name\":\"plan.pdf\",\"contentType\":\"application/pdf\",\"size\":10}]}";
        } else {
            out = "{}";
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(200, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    @Test
    void outlookReadsPagesUnderGraphAndMarksPrivateEmails() {
        MailConnector.Batch b =
                outlook.initial("t", Instant.parse("2026-10-01T00:00:00Z"), null, 100);
        assertThat(b.headers()).extracting(MailConnector.Header::id).containsExactly("o1", "o2");
        MailConnector.Header first = b.headers().get(0);
        assertThat(first.from()).isEqualTo("client@client.ma");
        assertThat(first.to()).containsExactly("agent@agence.ma");
        assertThat(first.key()).isEqualTo("<o1@x>");
        assertThat(first.threadId()).isEqualTo("conv-1");
        assertThat(first.confidential()).isFalse();
        assertThat(b.headers().get(1).confidential()).isTrue(); // R-MEL-02
        assertThat(b.done()).isFalse();
        assertThat(calls.get(0)).contains("receivedDateTime ge 2026-10-01T00:00:00Z");

        MailConnector.Batch next = outlook.initial("t", Instant.EPOCH, b.cursor(), 100);
        assertThat(next.headers()).extracting(MailConnector.Header::id).containsExactly("o3");
        assertThat(next.done()).isTrue();
        // Un lien de page qui sort de Graph n'est pas suivi.
        assertThat(outlook.initial("t", Instant.EPOCH, "https://ailleurs.test/x", 10).headers())
                .extracting(MailConnector.Header::id)
                .containsExactly("o1", "o2");
        // R-MEL-03 : rien d'autre que des lectures.
        assertThat(calls).allMatch(c -> c.startsWith("GET "));
    }

    @Test
    void outlookChangesMoveTheCursorToTheLastEmail() {
        MailConnector.Batch b = outlook.changes("t", "2026-12-01T00:00:00Z", 100);
        assertThat(b.headers()).hasSize(3);
        assertThat(b.cursor()).isEqualTo("2026-12-20T10:00:00Z");
        assertThat(b.done()).isTrue();
        assertThat(outlook.changes("t", "pas une date", 10).expired()).isTrue();
    }

    @Test
    void htmlIsReducedToTextAndAttachmentsAreListed() {
        MailConnector.Body body = outlook.body("t", "o1");
        assertThat(body.text()).isEqualTo("Bonjour Salma\nSamedi ?");
        assertThat(body.attachments())
                .extracting(MailConnector.Attachment::name)
                .containsExactly("plan.pdf");
    }

    @Test
    void addressesAndReferencesAreReadFromHeaders() {
        assertThat(MailText.addresses("Salma <Salma@Client.ma>, b@x.ma ; salma@client.ma"))
                .containsExactly("salma@client.ma", "b@x.ma");
        assertThat(MailText.messageIds("<a@x>", "<b@y> <a@x>")).containsExactly("<a@x>", "<b@y>");
        assertThat(MailSyncService.preview("Objet", "Texte")).isEqualTo("Objet\nTexte");
        MailPrivateSenders.Rules rules =
                new MailPrivateSenders.Rules(
                        java.util.Set.of("maman@famille.ma"), java.util.Set.of("clinique.ma"));
        assertThat(rules.matches("rdv@rdv.clinique.ma")).isTrue();
        assertThat(rules.matches("x@maclinique.ma")).isFalse();
        assertThat(rules.matches("MAMAN@famille.ma")).isTrue();
        assertThat(MailPrivateSenders.normalize(" @Clinique.MA ")).isEqualTo("clinique.ma");
    }

    @Test
    void gmailHeaderSkipsDraftsAndSpam() throws Exception {
        var json =
                MailHttp.JSON.readTree(
                        "{\"id\":\"g1\",\"threadId\":\"t1\",\"labelIds\":[\"SPAM\"],\"internalDate\":\"1700000000000\","
                                + "\"payload\":{\"headers\":[{\"name\":\"From\",\"value\":\"X <x@y.ma>\"},"
                                + "{\"name\":\"In-Reply-To\",\"value\":\"<r@z>\"}]}}");
        MailConnector.Header h = GoogleMailConnector.header(json);
        assertThat(h.draft()).isTrue();
        assertThat(h.key()).isEqualTo("gmail:g1");
        assertThat(h.references()).containsExactly("<r@z>");
        assertThat(h.at()).isEqualTo(Instant.ofEpochMilli(1700000000000L));
    }
}
