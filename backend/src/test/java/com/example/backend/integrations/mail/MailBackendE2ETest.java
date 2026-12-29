package com.example.backend.integrations.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationProvider;
import com.example.backend.integrations.connections.IntegrationTester;
import com.example.backend.integrations.connections.IntegrationTesterRepository;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import com.example.backend.mandate.OrgScope;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * E-mails Gmail rattachés aux dossiers (SF-17 lot 1) contre un faux serveur Gmail : lecture des 90
 * jours, seuls les e-mails des clients gardés, adresses privées, plusieurs dossiers, conversation
 * suivie, rattachement et retrait à la main, droits, déconnexion, lecture seule chez Google.
 */
@BackendE2ETest
@TestPropertySource(
        properties = {
            "atlas.mail.enabled=true",
            "atlas.calendar.google.client-id=google-client",
            "atlas.calendar.google.client-secret=google-secret",
            "atlas.consent.public-base-url=https://atlas.test"
        })
class MailBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";
    private static final String AGENT = "agent-boite";
    private static final String COLLEAGUE = "agent-voisin-mail";
    private static final String OWN = "agent@gmail.test";
    private static final String CLIENT = "salma@client.ma";

    @Autowired private GoogleMailConnector google;
    @Autowired private MailSyncService sync;
    @Autowired private OrgScope orgScope;
    @Autowired private IntegrationTesterRepository testers;
    @Autowired private com.example.backend.utils.BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private jakarta.persistence.EntityManager em;

    @Autowired(required = false)
    private JwtAuthenticationConverter converter;

    private HttpServer fake;
    private final List<String> calls = new CopyOnWriteArrayList<>();

    /** Boîte Gmail du faux serveur, dans l'ordre d'arrivée. */
    private final Map<String, Mail> box = new LinkedHashMap<>();

    private long history = 100;

    private record Mail(
            String id,
            String thread,
            String from,
            String to,
            String cc,
            String subject,
            String text,
            List<String> labels,
            String messageId,
            String inReplyTo,
            long at,
            long history,
            boolean attachment) {}

    @BeforeEach
    void fakeGmail() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        google.pointTo("http://127.0.0.1:" + fake.getAddress().getPort());
        synchronized (box) {
            box.clear();
        }
        calls.clear();
        history = 100;
        for (String sub : List.of(AGENT, COLLEAGUE)) {
            if (!testers.existsByProviderAndProductAndEmail(
                    IntegrationProvider.GOOGLE, IntegrationProduct.MAIL, sub + "@agence.ma")) {
                testers.save(
                        new IntegrationTester(
                                IntegrationProvider.GOOGLE,
                                IntegrationProduct.MAIL,
                                sub + "@agence.ma",
                                "test"));
            }
        }
    }

    @AfterEach
    void stop() {
        fake.stop(0);
        google.pointTo("http://127.0.0.1:9");
        jdbc.update("DELETE FROM integration_private_sender WHERE org_id = ?", ORG);
    }

    // ── faux Gmail ──────────────────────────────────────────────────────────

    private Mail mail(
            String id,
            String thread,
            String from,
            String to,
            String subject,
            String text,
            Duration ago,
            String... labels) {
        return add(
                new Mail(
                        id,
                        thread,
                        from,
                        to,
                        null,
                        subject,
                        text,
                        List.of(labels),
                        "<" + id + "@mail.test>",
                        null,
                        Instant.now().minus(ago).toEpochMilli(),
                        ++history,
                        false));
    }

    private Mail add(Mail m) {
        synchronized (box) {
            box.put(m.id(), m);
        }
        return m;
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> out = new HashMap<>();
        if (raw == null) return out;
        for (String p : raw.split("&")) {
            int eq = p.indexOf('=');
            String k = URLDecoder.decode(eq < 0 ? p : p.substring(0, eq), StandardCharsets.UTF_8);
            String v = eq < 0 ? "" : URLDecoder.decode(p.substring(eq + 1), StandardCharsets.UTF_8);
            out.putIfAbsent(k, v);
        }
        return out;
    }

    private String headers(Mail m) {
        List<String> h = new ArrayList<>();
        h.add(header("From", m.from()));
        h.add(header("To", m.to()));
        if (m.cc() != null) h.add(header("Cc", m.cc()));
        h.add(header("Subject", m.subject()));
        h.add(header("Message-ID", m.messageId()));
        if (m.inReplyTo() != null) h.add(header("In-Reply-To", m.inReplyTo()));
        return String.join(",", h);
    }

    private static String header(String name, String value) {
        return "{\"name\":\"" + name + "\",\"value\":\"" + value + "\"}";
    }

    private String json(Mail m, boolean full) {
        String labels =
                m.labels().stream().map(l -> "\"" + l + "\"").collect(Collectors.joining(","));
        String payload;
        if (full) {
            String data =
                    Base64.getUrlEncoder()
                            .encodeToString(m.text().getBytes(StandardCharsets.UTF_8));
            String parts =
                    "{\"mimeType\":\"text/plain\",\"body\":{\"data\":\""
                            + data
                            + "\"}}"
                            + (m.attachment()
                                    ? ",{\"mimeType\":\"application/pdf\",\"filename\":\"offre.pdf\","
                                            + "\"body\":{\"attachmentId\":\"att-1\",\"size\":2048}}"
                                    : "");
            payload =
                    "{\"mimeType\":\"multipart/mixed\",\"headers\":["
                            + headers(m)
                            + "],\"parts\":["
                            + parts
                            + "]}";
        } else {
            payload = "{\"headers\":[" + headers(m) + "]}";
        }
        return "{\"id\":\"%s\",\"threadId\":\"%s\",\"labelIds\":[%s],\"internalDate\":\"%d\",\"payload\":%s}"
                .formatted(m.id(), m.thread(), labels, m.at(), payload);
    }

    private void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        Map<String, String> q = query(x.getRequestURI().getRawQuery());
        calls.add(x.getRequestMethod() + " " + path);
        String auth = x.getRequestHeaders().getFirst("Authorization");
        int code = 200;
        String out;
        List<Mail> all;
        synchronized (box) {
            all = new ArrayList<>(box.values());
        }
        String users = "/gmail/v1/users/me";
        if (path.equals("/token")) {
            out =
                    "{\"access_token\":\"at-1\",\"refresh_token\":\"rt-1\",\"expires_in\":3600,"
                            + "\"scope\":\"openid email https://www.googleapis.com/auth/gmail.readonly"
                            + " https://www.googleapis.com/auth/gmail.send\"}";
        } else if (!"Bearer at-1".equals(auth)) {
            code = 401;
            out = "{}";
        } else if (path.equals("/userinfo")) {
            out = "{\"email\":\"" + OWN + "\"}";
        } else if (path.equals(users + "/profile")) {
            out = "{\"historyId\":\"" + history + "\"}";
        } else if (path.equals(users + "/messages")) {
            String search = q.getOrDefault("q", "");
            List<Mail> found;
            if (search.startsWith("after:")) {
                long after = Long.parseLong(search.substring(6)) * 1000;
                found = all.stream().filter(m -> m.at() > after).toList();
            } else {
                String s = search.toLowerCase();
                found =
                        all.stream()
                                .filter(
                                        m ->
                                                m.subject().toLowerCase().contains(s)
                                                        || m.from().contains(s))
                                .toList();
            }
            int max = Integer.parseInt(q.getOrDefault("maxResults", "100"));
            int from = Integer.parseInt(q.getOrDefault("pageToken", "0"));
            List<Mail> page =
                    found.subList(Math.min(from, found.size()), Math.min(from + max, found.size()));
            out =
                    "{\"messages\":["
                            + page.stream()
                                    .map(
                                            m ->
                                                    "{\"id\":\""
                                                            + m.id()
                                                            + "\",\"threadId\":\""
                                                            + m.thread()
                                                            + "\"}")
                                    .collect(Collectors.joining(","))
                            + "],\"resultSizeEstimate\":"
                            + found.size()
                            + (from + max < found.size()
                                    ? ",\"nextPageToken\":\"" + (from + max) + "\""
                                    : "")
                            + "}";
        } else if (path.startsWith(users + "/messages/")) {
            String id = path.substring((users + "/messages/").length());
            Mail m = all.stream().filter(y -> y.id().equals(id)).findFirst().orElse(null);
            if (m == null) {
                code = 404;
                out = "{}";
            } else {
                out = json(m, "full".equals(q.get("format")));
            }
        } else if (path.equals(users + "/history")) {
            long start = Long.parseLong(q.get("startHistoryId"));
            out =
                    "{\"history\":[{\"messagesAdded\":["
                            + all.stream()
                                    .filter(m -> m.history() > start)
                                    .map(m -> "{\"message\":{\"id\":\"" + m.id() + "\"}}")
                                    .collect(Collectors.joining(","))
                            + "]}],\"historyId\":\""
                            + history
                            + "\"}";
        } else if (path.startsWith(users + "/threads/")) {
            String id = path.substring((users + "/threads/").length());
            out =
                    "{\"id\":\""
                            + id
                            + "\",\"messages\":["
                            + all.stream()
                                    .filter(m -> m.thread().equals(id))
                                    .map(m -> json(m, false))
                                    .collect(Collectors.joining(","))
                            + "]}";
        } else if (path.equals("/revoke")) {
            out = "{}";
        } else {
            code = 404;
            out = "{}";
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    // ── outils ──────────────────────────────────────────────────────────────

    /** Membre dont le jeton porte une adresse : inscrite comme testeur Gmail (EX-MEL-014). */
    private RequestPostProcessor member(String sub, String role) {
        Jwt base = createMockJwt(ORG, sub, role);
        Jwt token =
                Jwt.withTokenValue(base.getTokenValue())
                        .headers(h -> h.putAll(base.getHeaders()))
                        .claims(c -> c.putAll(base.getClaims()))
                        .claim("email", sub + "@agence.ma")
                        .build();
        return converter == null
                ? asUser(ORG, sub, role)
                : jwt().jwt(token).authorities(j -> converter.convert(j).getAuthorities());
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG)
                        .with(member(sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions agent(MockHttpServletRequestBuilder b) throws Exception {
        return as(b, AGENT, "AGENT");
    }

    /** Le membre relie Gmail par les routes du socle ; la première lecture part aussitôt. */
    private long connect(String sub) throws Exception {
        MockHttpServletResponse started =
                as(post("/api/v1/integrations/mail/google/connect"), sub, "AGENT")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        String url =
                objectMapper
                        .readTree(started.getContentAsString())
                        .get("authorizationUrl")
                        .asText();
        assertThat(url).contains("gmail.readonly").contains("gmail.send");
        String state =
                URLDecoder.decode(
                        url.replaceAll(".*[?&]state=([^&]+).*", "$1"), StandardCharsets.UTF_8);
        Cookie browser =
                new Cookie(
                        OAuthBrowserCookie.NAME,
                        started.getCookie(OAuthBrowserCookie.NAME).getValue());
        mockMvc.perform(
                        get("/api/v1/portal/integrations/oauth/callback")
                                .param("code", "code-1")
                                .param("state", state)
                                .cookie(browser))
                .andExpect(status().isFound());
        em.flush();
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM integration_connection WHERE org_id = ? AND user_id = ? AND"
                                + " product = 'MAIL' AND status <> 'DECONNECTEE'",
                        Long.class,
                        ORG,
                        sub);
        // Le test tient une transaction : la lecture d'après connexion est lancée à la main.
        syncNow(id);
        return id;
    }

    private MailSyncService.Result syncNow(long connection) {
        return orgScope.as(ORG, () -> sync.syncById(connection)).orElseThrow();
    }

    /** Dossier ouvert dont le client a cette adresse ; suivi par {@code assigned}. */
    private Dossier dossier(String name, String email, String assigned) {
        Dossier d = data.dossierBuilder().withOrgId(ORG).withLeadName(name).persist();
        jdbc.update(
                "UPDATE lead SET email = ? WHERE id = (SELECT lead_id FROM dossier WHERE id = ?)",
                email,
                d.getId());
        if (assigned != null) {
            jdbc.update("UPDATE dossier SET assigned_to = ? WHERE id = ?", assigned, d.getId());
        }
        em.flush();
        em.clear();
        return d;
    }

    /** E-mails rattachés au dossier (message_dossier). */
    private int emails(Long dossierId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM message_dossier WHERE dossier_id = ?",
                Integer.class,
                dossierId);
    }

    private int rows(String key) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM message WHERE org_id = ? AND mail_key = ?",
                Integer.class,
                ORG,
                key);
    }

    private JsonNode list(Long dossierId) throws Exception {
        return objectMapper.readTree(
                agent(get("/api/v1/dossiers/" + dossierId + "/emails"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    // ── cas ─────────────────────────────────────────────────────────────────

    @Test
    void initialReadKeepsOnlyClientEmailsAndNeverWritesAtGoogle() throws Exception {
        Dossier d = dossier("Salma Idrissi", CLIENT, AGENT);
        mail(
                "m1",
                "t1",
                "Salma <" + CLIENT + ">",
                OWN,
                "Visite samedi",
                "Bonjour, samedi 10 h ?",
                Duration.ofDays(3),
                "INBOX");
        mail(
                "m2",
                "t2",
                "Inconnu <promo@boutique.ma>",
                OWN,
                "Soldes",
                "Promo",
                Duration.ofDays(2),
                "INBOX");
        mail(
                "m3",
                "t1",
                OWN,
                CLIENT,
                "Re: Visite samedi",
                "C'est noté.",
                Duration.ofDays(2),
                "SENT");
        add(
                new Mail(
                        "m4",
                        "t4",
                        CLIENT,
                        OWN,
                        null,
                        "Offre",
                        "Voici notre offre.",
                        List.of("INBOX"),
                        "<m4@mail.test>",
                        null,
                        Instant.now().minus(Duration.ofDays(1)).toEpochMilli(),
                        ++history,
                        true));
        mail("m5", "t5", OWN, CLIENT, "Brouillon", "pas fini", Duration.ofDays(1), "DRAFT");
        mail("m6", "t6", CLIENT, OWN, "Ancien", "il y a longtemps", Duration.ofDays(120), "INBOX");

        long connection = connect(AGENT);

        // CA-MEL-001 et CA-MEL-002 : les e-mails du client sont dans son dossier, le reste n'est
        // pas gardé.
        assertThat(emails(d.getId())).isEqualTo(3);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message WHERE org_id = ? AND (subject = 'Soldes'"
                                        + " OR subject = 'Brouillon' OR subject = 'Ancien')",
                                Integer.class,
                                ORG))
                .isZero();
        JsonNode list = list(d.getId());
        assertThat(list.get(0).get("subject").asText()).isEqualTo("Offre");
        assertThat(list.get(0).get("attachments").get(0).get("name").asText())
                .isEqualTo("offre.pdf");
        assertThat(list.get(0).get("attachedByHand").asBoolean()).isFalse();
        assertThat(list.get(0).get("canRemove").asBoolean()).isTrue();
        JsonNode reply = list.get(1);
        assertThat(reply.get("direction").asText()).isEqualTo("OUTBOUND");
        assertThat(reply.get("to").get(0).asText()).isEqualTo(CLIENT);
        assertThat(list.get(2).get("from").asText()).isEqualTo(CLIENT);
        assertThat(list.get(2).get("text").asText()).isEqualTo("Bonjour, samedi 10 h ?");
        // Un e-mail n'a pas de dossier propre (message.dossier_id vide) : il se lit par ses
        // rattachements, jamais par la liste générale des messages ni par son identifiant seul.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message WHERE org_id = ? AND mail_key IS NOT NULL"
                                        + " AND dossier_id IS NOT NULL",
                                Integer.class,
                                ORG))
                .isZero();
        agent(
                        get("/api/v1/messages")
                                .param("dossierId", d.getId().toString())
                                .param("channel", "EMAIL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));
        agent(get("/api/v1/messages/" + list.get(0).get("id").asLong()))
                .andExpect(status().isNotFound());

        agent(get("/api/v1/integrations/mail/mailboxes"))
                .andExpect(jsonPath("$[0].connectionId").value(connection))
                .andExpect(jsonPath("$[0].account").value(OWN))
                .andExpect(jsonPath("$[0].phase").value("LIVE"))
                .andExpect(jsonPath("$[0].read").value(5));

        // CA-MEL-009 : rien d'autre que des lectures chez Google.
        assertThat(calls.stream().filter(c -> !c.startsWith("GET ")).toList())
                .containsOnly("POST /token");
        assertThat(calls).noneMatch(c -> c.contains("/modify") || c.contains("/trash"));
        // Seuls les e-mails gardés sont lus en entier.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message WHERE org_id = ? AND subject = 'Soldes'",
                                Integer.class,
                                ORG))
                .isZero();
    }

    @Test
    void aPrivateDomainIsNeverAttached() throws Exception {
        Dossier d = dossier("Salma Idrissi", CLIENT, AGENT);
        agent(
                        put("/api/v1/integrations/mail/private-senders")
                                .content("{\"values\":[\"pas une adresse\"]}"))
                .andExpect(status().isBadRequest());
        agent(
                        put("/api/v1/integrations/mail/private-senders")
                                .content("{\"values\":[\"@Clinique.ma\", \" maman@famille.ma \"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.values.length()").value(2));
        agent(get("/api/v1/integrations/mail/private-senders"))
                .andExpect(jsonPath("$.values[0]").value("clinique.ma"));
        // Un collègue ne voit pas les adresses privées du membre.
        as(get("/api/v1/integrations/mail/private-senders"), COLLEAGUE, "AGENT")
                .andExpect(jsonPath("$.values.length()").value(0));
        add(
                new Mail(
                        "p1",
                        "tp",
                        "rdv@rdv.clinique.ma",
                        OWN,
                        CLIENT,
                        "Votre rendez-vous",
                        "Mardi",
                        List.of("INBOX"),
                        "<p1@mail.test>",
                        null,
                        Instant.now().minus(Duration.ofDays(1)).toEpochMilli(),
                        ++history,
                        false));
        mail("p2", "tq", CLIENT, OWN, "Question", "Le prix ?", Duration.ofDays(1), "INBOX");

        connect(AGENT);

        // CA-MEL-003 : le client est en copie, l'e-mail de la clinique n'est pas rattaché.
        assertThat(list(d.getId()).findValuesAsText("subject")).containsExactly("Question");
    }

    @Test
    void oneEmailForTwoDossiersThenTheConversationFollowsThem() throws Exception {
        Dossier buy = dossier("Salma achat", CLIENT, COLLEAGUE);
        Dossier rent = dossier("Salma location", CLIENT, AGENT);
        Dossier closed = dossier("Salma ancienne", CLIENT, AGENT);
        jdbc.update(
                "UPDATE dossier SET status = 'LOST', status_code = 'CRM_CLOSED_LOST' WHERE id = ?",
                closed.getId());
        em.clear();
        mail(
                "c1",
                "tc",
                CLIENT,
                OWN,
                "Mes recherches",
                "Achat ou location",
                Duration.ofDays(2),
                "INBOX");

        long connection = connect(AGENT);
        // EX-MEL-004 : dans les deux dossiers ouverts, pas dans le dossier perdu ; un seul e-mail,
        // deux rattachements (message_dossier).
        assertThat(emails(buy.getId())).isEqualTo(1);
        assertThat(emails(rent.getId())).isEqualTo(1);
        assertThat(emails(closed.getId())).isZero();
        assertThat(rows("<c1@mail.test>")).isEqualTo(1);

        // Une réponse d'une adresse inconnue dans la même conversation suit ses dossiers
        // (R-MEL-04).
        add(
                new Mail(
                        "c2",
                        "tc",
                        "mari@autre.ma",
                        OWN,
                        null,
                        "Re: Mes recherches",
                        "Je complète",
                        List.of("INBOX"),
                        "<c2@mail.test>",
                        "<c1@mail.test>",
                        Instant.now().toEpochMilli(),
                        ++history,
                        false));
        MailSyncService.Result r = syncNow(connection);
        assertThat(r.kept()).isEqualTo(2);
        assertThat(emails(buy.getId())).isEqualTo(2);
        // § 10 : l'agent qui suit le dossier est prévenu ; pas le propriétaire de la boîte.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE recipient = ? AND dossier_id = ?",
                                Integer.class,
                                COLLEAGUE,
                                buy.getId()))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE recipient = ? AND dossier_id = ?",
                                Integer.class,
                                AGENT,
                                rent.getId()))
                .isZero();
        // Une deuxième relève ne rattache rien deux fois.
        syncNow(connection);
        assertThat(emails(buy.getId())).isEqualTo(2);
        assertThat(rows("<c2@mail.test>")).isEqualTo(1);

        // Un dossier archivé, l'e-mail reste lisible dans l'autre.
        jdbc.update("UPDATE dossier SET archived_at = CURRENT_TIMESTAMP WHERE id = ?", buy.getId());
        em.clear();
        agent(get("/api/v1/dossiers/" + buy.getId() + "/emails")).andExpect(status().isNotFound());
        assertThat(list(rent.getId()).findValuesAsText("subject")).contains("Mes recherches");
        jdbc.update("UPDATE dossier SET archived_at = NULL WHERE id = ?", buy.getId());
        em.clear();

        // Retiré d'un dossier, il reste dans l'autre ; retiré du dernier, il reste gardé sans
        // dossier
        // et peut être rattaché de nouveau à la main.
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM message WHERE mail_key = '<c1@mail.test>'", Long.class);
        agent(delete("/api/v1/emails/" + id + "/dossiers/" + buy.getId()))
                .andExpect(status().isNoContent());
        assertThat(rows("<c1@mail.test>")).isEqualTo(1);
        assertThat(list(buy.getId()).findValuesAsText("subject")).doesNotContain("Mes recherches");
        assertThat(list(rent.getId()).findValuesAsText("subject")).contains("Mes recherches");
        agent(delete("/api/v1/emails/" + id + "/dossiers/" + rent.getId()))
                .andExpect(status().isNoContent());
        assertThat(rows("<c1@mail.test>")).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message_dossier WHERE message_id = ?",
                                Integer.class,
                                id))
                .isZero();
        assertThat(list(rent.getId()).findValuesAsText("subject")).doesNotContain("Mes recherches");
        agent(
                        post("/api/v1/dossiers/" + rent.getId() + "/emails/attach")
                                .content(
                                        "{\"connectionId\":"
                                                + connection
                                                + ",\"threadId\":\"tc\"}"))
                .andExpect(status().isOk());
        assertThat(rows("<c1@mail.test>")).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT id FROM message WHERE mail_key = '<c1@mail.test>'",
                                Long.class))
                .isEqualTo(id);
        assertThat(list(rent.getId()).findValuesAsText("subject")).contains("Mes recherches");
    }

    @Test
    void attachByHandThenRemoveAndItStaysRemoved() throws Exception {
        Dossier notary = dossier("Achat Benjelloun", "acheteur@client.ma", AGENT);
        mail(
                "n1",
                "tn",
                "etude@notaire.ma",
                OWN,
                "Compromis Benjelloun",
                "Projet joint",
                Duration.ofDays(4),
                "INBOX");
        mail(
                "n2",
                "tn",
                OWN,
                "etude@notaire.ma",
                "Re: Compromis Benjelloun",
                "Merci",
                Duration.ofDays(3),
                "SENT");
        long connection = connect(AGENT);
        assertThat(emails(notary.getId())).isZero(); // le notaire n'est pas un contact du dossier

        JsonNode hits =
                objectMapper.readTree(
                        agent(
                                        get("/api/v1/integrations/mail/search")
                                                .param("q", "benjelloun")
                                                .param("dossierId", notary.getId().toString()))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(hits.size()).isEqualTo(2);
        assertThat(hits.get(0).get("inDossier").asBoolean()).isFalse();
        // Recherche dans sa boîte seulement : un collègue sans boîte reliée n'y a pas accès.
        as(get("/api/v1/integrations/mail/search").param("q", "benjelloun"), COLLEAGUE, "AGENT")
                .andExpect(status().isConflict());

        agent(
                        post("/api/v1/dossiers/" + notary.getId() + "/emails/attach")
                                .content(
                                        "{\"connectionId\":"
                                                + connection
                                                + ",\"threadId\":\"tn\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attached").value(2));
        JsonNode list = list(notary.getId());
        assertThat(list.size()).isEqualTo(2);
        assertThat(list.get(0).get("attachedByHand").asBoolean()).isTrue();

        // La suite de la conversation suit le dossier (R-MEL-04).
        add(
                new Mail(
                        "n3",
                        "tn",
                        "etude@notaire.ma",
                        OWN,
                        null,
                        "Re: Compromis Benjelloun",
                        "Date de signature",
                        List.of("INBOX"),
                        "<n3@mail.test>",
                        "<n2@mail.test>",
                        Instant.now().toEpochMilli(),
                        ++history,
                        false));
        syncNow(connection);
        assertThat(emails(notary.getId())).isEqualTo(3);

        // Un collègue qui ne l'a pas rattaché ne le retire pas ; l'agent, oui.
        long first = list(notary.getId()).get(2).get("id").asLong();
        as(delete("/api/v1/emails/" + first + "/dossiers/" + notary.getId()), COLLEAGUE, "AGENT")
                .andExpect(status().isForbidden());
        agent(delete("/api/v1/emails/" + first + "/dossiers/" + notary.getId()))
                .andExpect(status().isNoContent());
        assertThat(emails(notary.getId())).isEqualTo(2);

        // Relire toute la boîte ne le remet pas.
        jdbc.update(
                "UPDATE integration_connection SET sync_cursor = NULL WHERE id = ?", connection);
        syncNow(connection);
        assertThat(emails(notary.getId())).isEqualTo(2);
    }

    @Test
    void aMemberWithoutAccessToTheDossierGets404() throws Exception {
        Dossier d = dossier("Client du voisin", CLIENT, COLLEAGUE);
        mail("r1", "tr", CLIENT, OWN, "Bonjour", "Texte", Duration.ofDays(1), "INBOX");
        connect(AGENT);
        assertThat(emails(d.getId())).isEqualTo(1);
        restrict(true);
        try {
            // CA-MEL-005 : le dossier d'un collègue, en « mes dossiers » seulement, reste fermé.
            agent(get("/api/v1/dossiers/" + d.getId() + "/emails"))
                    .andExpect(status().isNotFound());
            as(get("/api/v1/dossiers/" + d.getId() + "/emails"), COLLEAGUE, "AGENT")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].canRemove").value(false));
        } finally {
            restrict(false);
        }
        // Le propriétaire d'un agence voisine n'y accède jamais.
        mockMvc.perform(
                        get("/api/v1/dossiers/" + d.getId() + "/emails")
                                .header(TENANT_HEADER, "ORG-002")
                                .with(asUser("ORG-002", "agent-ailleurs", "AGENT")))
                .andExpect(status().isNotFound());
    }

    private void restrict(boolean on) throws Exception {
        as(
                        put("/api/v1/team/settings")
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"),
                        "chef-boite",
                        "ADMIN")
                .andExpect(status().isOk());
    }

    @Test
    void disconnectingKeepsTheEmailsUnlessAskedToEraseThem() throws Exception {
        Dossier d = dossier("Salma Idrissi", CLIENT, AGENT);
        mail("k1", "tk", CLIENT, OWN, "Bonjour", "Texte", Duration.ofDays(1), "INBOX");
        long first = connect(AGENT);
        assertThat(emails(d.getId())).isEqualTo(1);

        // EX-INT-010, 011 : par défaut, ce qui est rattaché reste.
        agent(delete("/api/v1/integrations/connections/" + first))
                .andExpect(status().isNoContent());
        assertThat(emails(d.getId())).isEqualTo(1);

        mail("k2", "tk2", CLIENT, OWN, "Autre", "Texte", Duration.ofHours(5), "INBOX");
        long second = connect(AGENT);
        assertThat(emails(d.getId())).isEqualTo(2);
        // CA-INT-006 : « Les effacer aussi » retire ce que cette boîte a lu.
        agent(delete("/api/v1/integrations/connections/" + second).param("purge", "true"))
                .andExpect(status().isNoContent());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message WHERE org_id = ? AND channel = 'EMAIL'"
                                        + " AND connection_id = ?",
                                Integer.class,
                                ORG,
                                second))
                .isZero();
        assertThat(emails(d.getId())).isZero();
    }

    @Test
    void gmailReadingIsOfferedOnlyToTestersUntilGoogleVerifiesIt() throws Exception {
        // EX-MEL-014 : l'accès anticipé est posé par V263 ; un membre non inscrit ne relie pas
        // Gmail.
        mockMvc.perform(
                        post("/api/v1/integrations/mail/google/connect")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent-non-testeur", "AGENT")))
                .andExpect(status().isForbidden())
                .andExpect(
                        result ->
                                assertThat(
                                                result.getResponse().getContentAsString()
                                                        + result.getResponse().getErrorMessage())
                                        .contains("INTEGRATION_EARLY_ACCESS"));
    }

    @Test
    void deletingADossierKeepsItsEmails() throws Exception {
        // Règle d'Adel du 2026-12-29 : effacer un dossier n'efface aucun e-mail, seulement ses
        // rattachements (la colonne message.dossier_id est vide pour les e-mails).
        Dossier first = dossier("Salma achat", CLIENT, AGENT);
        Dossier second = dossier("Salma location", CLIENT, AGENT);
        mail("x1", "tx", CLIENT, OWN, "Deux dossiers", "Texte", Duration.ofDays(1), "INBOX");
        connect(AGENT);
        long id =
                jdbc.queryForObject(
                        "SELECT id FROM message WHERE mail_key = '<x1@mail.test>'", Long.class);

        em.flush();
        jdbc.update("DELETE FROM dossier WHERE id = ?", first.getId());
        em.clear();
        assertThat(rows("<x1@mail.test>")).isEqualTo(1);
        assertThat(list(second.getId()).findValuesAsText("subject")).contains("Deux dossiers");

        // Son dernier dossier effacé, l'e-mail reste aussi, sans rattachement.
        jdbc.update("DELETE FROM dossier WHERE id = ?", second.getId());
        em.clear();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM message_dossier WHERE message_id = ?",
                                Integer.class,
                                id))
                .isZero();
    }
}
