package com.example.backend.integrations.contacts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import com.example.backend.mandate.OrgScope;
import com.example.backend.people.ContactEntity;
import com.example.backend.people.ContactRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Import des contacts Google (SF-18) contre un faux serveur Google : lecture sans rien garder,
 * import choisi, doublons reconnus au téléphone international, accord « non renseigné », suivi des
 * téléphones et e-mails, contacts supprimés gardés, groupes suivis, dossier dans la foulée.
 */
@BackendE2ETest
@TestPropertySource(
        properties = {
            "atlas.contacts.enabled=true",
            "atlas.calendar.google.client-id=google-client",
            "atlas.calendar.google.client-secret=google-secret",
            "atlas.consent.public-base-url=https://atlas.test"
        })
class AppContactsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-001";
    private static final String AGENT = "agent-carnet";
    private static final String COLLEAGUE = "agent-voisin";
    private static final String BASE = "/api/v1/integrations/contacts";
    private static final String GROUP = "contactGroups/clients";

    @Autowired private GoogleContactsConnector google;
    @Autowired private ContactSyncService sync;
    @Autowired private ContactRepository contacts;
    @Autowired private ContactLinkRepository links;
    @Autowired private OrgScope orgScope;
    @Autowired private com.example.backend.utils.BackendE2ETestDataBuilder data;
    @Autowired private JdbcTemplate jdbc;

    @Autowired
    private com.example.backend.integrations.connections.IntegrationConnectionRepository
            connections;

    private HttpServer fake;
    private final List<String> calls = new CopyOnWriteArrayList<>();

    /** Carnet Google du faux serveur : identifiant → JSON de la personne. */
    private final Map<String, String> book = new java.util.concurrent.ConcurrentHashMap<>();

    private volatile boolean revoked;

    @BeforeEach
    void fakeGoogle() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        google.pointTo("http://127.0.0.1:" + fake.getAddress().getPort());
        book.clear();
        person("people/c1", "Karim A.", "0600000000", null, null);
        person("people/c2", "Salma Idrissi", "+212 661-112233", "salma@exemple.ma", GROUP);
        person("people/c3", "Maman", null, null, null);
        person("people/c4", "Notaire Benjelloun", null, "etude@notaire.ma", GROUP);
    }

    @AfterEach
    void stop() {
        fake.stop(0);
        google.pointTo("http://127.0.0.1:9");
    }

    private void person(String id, String name, String phone, String email, String group) {
        book.put(
                id,
                "{\"resourceName\":\"%s\",\"names\":[{\"displayName\":\"%s\"}]%s%s%s,\"metadata\":{\"sources\":[{\"updateTime\":\"2026-12-01T10:00:00Z\"}]}}"
                        .formatted(
                                id,
                                name,
                                phone == null
                                        ? ""
                                        : ",\"phoneNumbers\":[{\"value\":\"" + phone + "\"}]",
                                email == null
                                        ? ""
                                        : ",\"emailAddresses\":[{\"value\":\"" + email + "\"}]",
                                group == null
                                        ? ""
                                        : ",\"memberships\":[{\"contactGroupMembership\":{\"contactGroupResourceName\":\""
                                                + group
                                                + "\"}}]"));
    }

    private void handle(HttpExchange x) throws IOException {
        String path = x.getRequestURI().getPath();
        calls.add(x.getRequestMethod() + " " + path);
        String auth = x.getRequestHeaders().getFirst("Authorization");
        int code = 200;
        String out;
        if (path.equals("/token")) {
            code = revoked ? 400 : 200;
            out =
                    revoked
                            ? "{\"error\":\"invalid_grant\"}"
                            : "{\"access_token\":\"at-1\",\"refresh_token\":\"rt-1\",\"expires_in\":3600,"
                                    + "\"scope\":\"openid email https://www.googleapis.com/auth/contacts.readonly\"}";
        } else if (revoked || !"Bearer at-1".equals(auth)) {
            code = 401;
            out = "{}";
        } else if (path.equals("/userinfo")) {
            out = "{\"email\":\"agent@gmail.test\"}";
        } else if (path.equals("/v1/contactGroups")) {
            out =
                    "{\"contactGroups\":[{\"resourceName\":\""
                            + GROUP
                            + "\",\"formattedName\":\"Clients 2026\",\"groupType\":\"USER_CONTACT_GROUP\"},"
                            + "{\"resourceName\":\"contactGroups/myContacts\",\"name\":\"myContacts\","
                            + "\"groupType\":\"SYSTEM_CONTACT_GROUP\"}]}";
        } else if (path.equals("/v1/people/me/connections")) {
            out =
                    "{\"connections\":["
                            + book.keySet().stream()
                                    .sorted()
                                    .map(book::get)
                                    .collect(Collectors.joining(","))
                            + "],\"totalItems\":"
                            + book.size()
                            + "}";
        } else {
            code = 404;
            out = "{}";
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String sub, String role)
            throws Exception {
        return mockMvc.perform(
                b.header(TENANT_HEADER, ORG)
                        .with(asUser(ORG, sub, role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions agent(MockHttpServletRequestBuilder b) throws Exception {
        return as(b, AGENT, "AGENT");
    }

    /** Le membre relie ses contacts Google par les routes du socle ; renvoie la connexion. */
    private long connect(String sub) throws Exception {
        MockHttpServletResponse started =
                as(post("/api/v1/integrations/contacts/google/connect"), sub, "AGENT")
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse();
        String url =
                objectMapper
                        .readTree(started.getContentAsString())
                        .get("authorizationUrl")
                        .asText();
        assertThat(url)
                .contains("contacts.readonly")
                .doesNotContain("contacts.other")
                .doesNotContain("auth/contacts&"); // lecture seule (EX-CTC-001)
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
                .andExpect(status().isFound())
                .andExpect(
                        header().string(
                                        "Location",
                                        org.hamcrest.Matchers.containsString("connexion=")));
        return jdbc.queryForObject(
                "SELECT id FROM integration_connection WHERE org_id = ? AND user_id = ? AND"
                        + " product = 'CONTACTS'",
                Long.class,
                ORG,
                sub);
    }

    private ContactEntity contact(String name, String phone, String email) {
        return orgScope.as(
                ORG,
                () -> {
                    ContactEntity c = new ContactEntity();
                    c.setOrgId(ORG);
                    c.setDisplayName(name);
                    c.setPhone(phone);
                    c.setEmail(email);
                    return contacts.saveAndFlush(c);
                });
    }

    private int contactCount() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM contact WHERE org_id = ?", Integer.class, ORG);
    }

    private JsonNode importing(long connection, String body) throws Exception {
        return objectMapper.readTree(
                agent(post(BASE + "/" + connection + "/import").content(body))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private static JsonNode line(JsonNode report, String id) {
        for (JsonNode l : report.get("lines")) {
            if (id.equals(l.get("id").asText())) return l;
        }
        throw new AssertionError("Pas de ligne pour " + id);
    }

    private AppContactImportResult syncNow(long connection) {
        return new AppContactImportResult(
                orgScope.as(ORG, () -> sync.syncById(connection)).orElseThrow());
    }

    private record AppContactImportResult(ContactSyncService.Result r) {}

    @Test
    void readingTheBookSavesNothing() throws Exception {
        long connection = connect(AGENT);
        int before = contactCount();
        agent(get(BASE + "/connections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(connection))
                .andExpect(jsonPath("$[0].account").value("agent@gmail.test"));

        // CA-CTC-001 : la liste s'ouvre puis se ferme, aucun contact n'a été créé.
        agent(get(BASE + "/" + connection + "/candidates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.groups.length()").value(1))
                .andExpect(jsonPath("$.groups[0].name").value("Clients 2026"))
                .andExpect(jsonPath("$.groups[0].size").value(2))
                .andExpect(jsonPath("$.people[?(@.id=='people/c3')].state").value("NO_DETAILS"))
                .andExpect(jsonPath("$.people[?(@.id=='people/c2')].phone").value("+212661112233"));
        // Recherche et filtre par groupe (EX-CTC-002).
        agent(get(BASE + "/" + connection + "/candidates").param("q", "salma"))
                .andExpect(jsonPath("$.people.length()").value(1));
        agent(get(BASE + "/" + connection + "/candidates").param("group", GROUP))
                .andExpect(jsonPath("$.people.length()").value(2));
        assertThat(contactCount()).isEqualTo(before);
        assertThat(links.findByConnectionIdOrderByIdAsc(connection)).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM integration_contact_member WHERE org_id = ?",
                                Integer.class,
                                ORG))
                .isZero();
    }

    @Test
    void importCreatesCompletesAndNeverDuplicates() throws Exception {
        ContactEntity karim = contact("Karim Alaoui", "+212600000000", null);
        long connection = connect(AGENT);
        int before = contactCount();
        String body = "{\"ids\":[\"people/c1\",\"people/c2\",\"people/c3\"],\"simulate\":true}";

        // Simulation : rien n'est écrit, l'écran voit la fiche connue (CA-CTC-002).
        JsonNode sim = importing(connection, body);
        assertThat(sim.get("simulated").asBoolean()).isTrue();
        assertThat(line(sim, "people/c1").get("outcome").asText()).isEqualTo("COMPLETED");
        assertThat(line(sim, "people/c1").get("match").get("id").asLong()).isEqualTo(karim.getId());
        assertThat(line(sim, "people/c1").get("match").get("sameName").asBoolean()).isFalse();
        assertThat(line(sim, "people/c2").get("outcome").asText()).isEqualTo("CREATED");
        assertThat(line(sim, "people/c3").get("outcome").asText()).isEqualTo("NO_DETAILS");
        assertThat(sim.get("withoutDetails").asInt()).isEqualTo(1);
        assertThat(contactCount()).isEqualTo(before);

        JsonNode done = importing(connection, body.replace(",\"simulate\":true", ""));
        assertThat(done.get("created").asInt()).isEqualTo(1);
        assertThat(done.get("completed").asInt()).isEqualTo(1);
        assertThat(done.get("importJobId").isNull()).isFalse();
        // 0600000000 = +212600000000 : pas de deuxième Karim.
        assertThat(contactCount()).isEqualTo(before + 1);
        long salma = line(done, "people/c2").get("contactId").asLong();
        ContactEntity created = orgScope.as(ORG, () -> contacts.findById(salma).orElseThrow());
        assertThat(created.getPhone()).isEqualTo("+212661112233");
        assertThat(created.getEmail()).isEqualTo("salma@exemple.ma");
        assertThat(created.getSource()).isEqualTo("GOOGLE_CONTACTS");
        assertThat(created.getImportJobId()).isEqualTo(done.get("importJobId").asLong());
        // CA-CTC-004 : aucun accord noté, « Non renseigné ».
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM consentement WHERE contact_id = ?",
                                Integer.class,
                                salma))
                .isZero();
        // L'import se retrouve dans « Imports récents », annulable 14 jours.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT kind FROM import_job WHERE id = ?",
                                String.class,
                                done.get("importJobId").asLong()))
                .isEqualTo("CONTACTS");
        assertThat(links.findByConnectionIdOrderByIdAsc(connection)).hasSize(2);

        // Rejoué : rien de plus.
        JsonNode again = importing(connection, body.replace(",\"simulate\":true", ""));
        assertThat(again.get("alreadyImported").asInt()).isEqualTo(2);
        assertThat(again.get("created").asInt()).isZero();
        assertThat(contactCount()).isEqualTo(before + 1);
    }

    @Test
    void agentChoosesForAKnownPerson() throws Exception {
        contact("Karim Alaoui", "+212600000000", null);
        long connection = connect(AGENT);
        int before = contactCount();
        JsonNode ignored =
                importing(
                        connection,
                        "{\"ids\":[\"people/c1\"],\"modes\":{\"people/c1\":\"IGNORE\"}}");
        assertThat(line(ignored, "people/c1").get("outcome").asText()).isEqualTo("IGNORED");
        assertThat(contactCount()).isEqualTo(before);
        JsonNode createdAnyway =
                importing(
                        connection,
                        "{\"ids\":[\"people/c1\"],\"modes\":{\"people/c1\":\"CREATE\"}}");
        assertThat(line(createdAnyway, "people/c1").get("outcome").asText()).isEqualTo("CREATED");
        assertThat(contactCount()).isEqualTo(before + 1);
        agent(
                        post(BASE + "/" + connection + "/import")
                                .content(
                                        "{\"ids\":[\"people/c2\"],\"modes\":{\"people/c2\":\"FUSION\"}}"))
                .andExpect(status().isBadRequest());
        agent(post(BASE + "/" + connection + "/import").content("{\"ids\":[]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void phoneAndEmailFollowGoogleUnlessChangedInAtlas() throws Exception {
        long connection = connect(AGENT);
        JsonNode done =
                importing(connection, "{\"ids\":[\"people/c2\",\"people/c4\",\"people/c1\"]}");
        long salma = line(done, "people/c2").get("contactId").asLong();
        long notaire = line(done, "people/c4").get("contactId").asLong();
        long karim = line(done, "people/c1").get("contactId").asLong();

        // L'agent corrige l'e-mail du notaire dans Atlas.
        agent(patch("/api/v1/contacts/" + notaire).content("{\"email\":\"maitre@notaire.ma\"}"))
                .andExpect(status().isOk());
        person("people/c2", "Salma Idrissi", "0662000000", "salma.new@exemple.ma", GROUP);
        person("people/c4", "Notaire Benjelloun", "0522000000", "autre@notaire.ma", GROUP);
        book.remove("people/c1");

        ContactSyncService.Result r = syncNow(connection).r();
        assertThat(r.updated()).isEqualTo(2);
        assertThat(r.keptAtlasValue()).isEqualTo(1);
        assertThat(r.removed()).isEqualTo(1);
        orgScope.run(
                ORG,
                () -> {
                    ContactEntity s = contacts.findById(salma).orElseThrow();
                    assertThat(s.getPhone()).isEqualTo("+212662000000");
                    assertThat(s.getEmail()).isEqualTo("salma.new@exemple.ma");
                    // CA-CTC-003 : la valeur d'Atlas est gardée ; le téléphone, vide, est repris.
                    ContactEntity n = contacts.findById(notaire).orElseThrow();
                    assertThat(n.getEmail()).isEqualTo("maitre@notaire.ma");
                    assertThat(n.getPhone()).isEqualTo("+212522000000");
                    // EX-CTC-008 : supprimé chez Google, gardé dans Atlas.
                    ContactEntity k = contacts.findById(karim).orElseThrow();
                    assertThat(k.getArchivedAt()).isNull();
                    assertThat(k.getPhone()).isEqualTo("+212600000000");
                });
        assertThat(
                        links.findByConnectionIdAndExternalId(connection, "people/c1")
                                .orElseThrow()
                                .getRemovedAt())
                .isNotNull();

        // Revenu chez Google (restauré) : de nouveau suivi.
        person("people/c1", "Karim A.", "0611111111", null, null);
        syncNow(connection);
        orgScope.run(
                ORG,
                () ->
                        assertThat(contacts.findById(karim).orElseThrow().getPhone())
                                .isEqualTo("+212611111111"));
    }

    @Test
    void followedGroupProposesNewcomersOncePerDay() throws Exception {
        long connection = connect(AGENT);
        JsonNode done =
                importing(
                        connection,
                        "{\"ids\":[\"people/c2\",\"people/c4\"],\"follow\":[\"" + GROUP + "\"]}");
        assertThat(done.get("followedGroups").get(0).asText()).isEqualTo("Clients 2026");
        int before = contactCount();

        person("people/c5", "Youssef Tazi", "0670000000", null, GROUP);
        person("people/c6", "Hind Lahlou", "0671000000", null, GROUP);
        assertThat(syncNow(connection).r().proposed()).isEqualTo(2);
        // Proposés, pas importés d'office (EX-CTC-006).
        assertThat(contactCount()).isEqualTo(before);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE recipient = ? AND subject LIKE ?",
                                Integer.class,
                                AGENT,
                                "%groupes suivis%"))
                .isEqualTo(1);
        agent(get(BASE + "/" + connection + "/candidates"))
                .andExpect(jsonPath("$.people[?(@.id=='people/c5')].state").value("PROPOSED"))
                .andExpect(jsonPath("$.groups[0].followed").value(true))
                .andExpect(jsonPath("$.groups[0].proposed").value(2));
        agent(get(BASE + "/groups"))
                .andExpect(jsonPath("$[0].name").value("Clients 2026"))
                .andExpect(jsonPath("$[0].proposed").value(2));

        // Un troisième venu le même jour : proposé, sans deuxième avis.
        person("people/c7", "Omar Fassi", "0672000000", null, GROUP);
        assertThat(syncNow(connection).r().proposed()).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE recipient = ? AND subject LIKE ?",
                                Integer.class,
                                AGENT,
                                "%groupes suivis%"))
                .isEqualTo(1);

        // Importé ou écarté : n'est plus proposé.
        importing(connection, "{\"ids\":[\"people/c5\"]}");
        agent(
                        post(BASE + "/" + connection + "/proposals/dismiss")
                                .content("{\"ids\":[\"people/c6\"]}"))
                .andExpect(jsonPath("$.dismissed").value(1));
        agent(get(BASE + "/" + connection + "/candidates"))
                .andExpect(jsonPath("$.people[?(@.id=='people/c5')].state").value("IMPORTED"))
                .andExpect(jsonPath("$.people[?(@.id=='people/c6')].state").value("NEW"))
                .andExpect(jsonPath("$.groups[0].proposed").value(1));

        long follow =
                objectMapper
                        .readTree(
                                agent(get(BASE + "/groups"))
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get(0)
                        .get("id")
                        .asLong();
        agent(delete(BASE + "/groups/" + follow)).andExpect(status().isNoContent());
        agent(get(BASE + "/groups")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void dossierFromAnImportedContact() throws Exception {
        long connection = connect(AGENT);
        JsonNode done = importing(connection, "{\"ids\":[\"people/c2\",\"people/c4\"]}");
        long salma = line(done, "people/c2").get("contactId").asLong();
        long notaire = line(done, "people/c4").get("contactId").asLong();
        int before = contactCount();

        JsonNode buyer =
                objectMapper.readTree(
                        agent(
                                        post(BASE + "/dossiers")
                                                .content(
                                                        "{\"contactId\":"
                                                                + salma
                                                                + ",\"kind\":\"BUYER\"}"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        long dossier = buyer.get("dossierId").asLong();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT l.contact_id FROM dossier d JOIN lead l ON l.id = d.lead_id"
                                        + " WHERE d.id = ?",
                                Long.class,
                                dossier))
                .isEqualTo(salma);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT case_type FROM dossier WHERE id = ?",
                                String.class,
                                dossier))
                .isEqualTo("CRM_LEAD_BUY");

        JsonNode seller =
                objectMapper.readTree(
                        agent(
                                        post(BASE + "/dossiers")
                                                .content(
                                                        "{\"contactId\":"
                                                                + notaire
                                                                + ",\"kind\":\"SELLER\"}"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT contact_id FROM dossier WHERE id = ?",
                                Long.class,
                                seller.get("dossierId").asLong()))
                .isEqualTo(notaire);
        // Le mandat prend la fiche importée : aucune autre personne créée.
        assertThat(contactCount()).isEqualTo(before);

        agent(post(BASE + "/dossiers").content("{\"contactId\":" + salma + "}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post(BASE + "/dossiers")
                                .content("{\"contactId\":" + salma + ",\"kind\":\"BUYER\"}")
                                .contentType(MediaType.APPLICATION_JSON)
                                .header(TENANT_HEADER, "ORG-002")
                                .with(asUser("ORG-002", "agent-b", "AGENT")))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheMemberUsesHisAddressBook() throws Exception {
        long connection = connect(AGENT);
        // Un collègue, un autre rôle, une autre agence : la connexion n'existe pas pour eux.
        as(get(BASE + "/" + connection + "/candidates"), COLLEAGUE, "AGENT")
                .andExpect(status().isNotFound());
        as(
                        post(BASE + "/" + connection + "/import")
                                .content("{\"ids\":[\"people/c2\"]}"),
                        COLLEAGUE,
                        "ADMIN")
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        get(BASE + "/" + connection + "/candidates")
                                .header(TENANT_HEADER, "ORG-002")
                                .with(asUser("ORG-002", AGENT, "AGENT")))
                .andExpect(status().isNotFound());
        as(get(BASE + "/connections"), "proprio", "OWNER").andExpect(status().isForbidden());
        // Abonnement en lecture seule, module coupé : vérifiés par le socle (IntegrationAccess).
    }

    @Test
    void restrictedAgentNeverSeesNorDuplicatesAColleaguesClient() throws Exception {
        ContactEntity client = contact("Karim Alaoui", "+212600000000", null);
        com.example.backend.entity.Dossier d =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Karim Alaoui")
                        .withLeadPhone("+212600000000")
                        .persist();
        jdbc.update("UPDATE dossier SET assigned_to = ? WHERE id = ?", COLLEAGUE, d.getId());
        Long lead =
                jdbc.queryForObject(
                        "SELECT lead_id FROM dossier WHERE id = ?", Long.class, d.getId());
        assertThat(lead).isNotNull();
        jdbc.update("UPDATE lead SET contact_id = ? WHERE id = ?", client.getId(), lead);
        long connection = connect(AGENT);
        int before = contactCount();
        restrict(true);
        try {
            JsonNode r = importing(connection, "{\"ids\":[\"people/c1\"]}");
            JsonNode l = line(r, "people/c1");
            assertThat(l.get("outcome").asText()).isEqualTo("HIDDEN");
            assertThat(l.get("match").isNull()).isTrue();
            assertThat(l.toString()).doesNotContain("Alaoui");
            assertThat(contactCount()).isEqualTo(before);
        } finally {
            restrict(false);
        }
    }

    private void restrict(boolean on) throws Exception {
        as(
                        put("/api/v1/team/settings")
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"),
                        "chef-carnet",
                        "ADMIN")
                .andExpect(status().isOk());
    }

    @Test
    void revokedAccessAsksToReconnect() throws Exception {
        long connection = connect(AGENT);
        revoked = true;
        jdbc.update(
                "UPDATE integration_connection SET token_expires_at = ? WHERE id = ?",
                java.sql.Timestamp.valueOf(java.time.LocalDateTime.now().minusMinutes(1)),
                connection);
        agent(get(BASE + "/" + connection + "/candidates"))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("CONTACTS_RECONNECT")));
        assertThat(
                        orgScope.as(
                                ORG,
                                () -> connections.findById(connection).orElseThrow().getStatus()))
                .isEqualTo(
                        com.example.backend.integrations.connections.ConnectionStatus
                                .A_RECONNECTER);
    }

    @Test
    void disconnectingKeepsContactsUnlessAskedToErase() throws Exception {
        long connection = connect(AGENT);
        JsonNode done = importing(connection, "{\"ids\":[\"people/c2\",\"people/c4\"]}");
        long salma = line(done, "people/c2").get("contactId").asLong();
        agent(post(BASE + "/dossiers").content("{\"contactId\":" + salma + ",\"kind\":\"BUYER\"}"))
                .andExpect(status().isOk());
        long notaire = line(done, "people/c4").get("contactId").asLong();

        agent(delete("/api/v1/integrations/connections/" + connection).param("purge", "true"))
                .andExpect(status().is2xxSuccessful());
        orgScope.run(
                ORG,
                () -> {
                    // Elle a un dossier : gardée. Lui n'en a pas : archivé, rien n'est effacé.
                    assertThat(contacts.findById(salma).orElseThrow().getArchivedAt()).isNull();
                    assertThat(contacts.findById(notaire).orElseThrow().getArchivedAt())
                            .isNotNull();
                });
        assertThat(links.findByConnectionIdOrderByIdAsc(connection)).isEmpty();
        // L'accès est retiré chez Google.
        assertThat(new ArrayList<>(calls)).contains("POST /revoke");
    }
}
