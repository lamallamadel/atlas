package com.example.backend.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.account.UserProfileEntity;
import com.example.backend.account.UserProfileRepository;
import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.mandate.OrgScope;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Téléphonie par Twilio (appel « pont ») contre un faux Twilio : l'administrateur enregistre le
 * compte et le numéro de l'agence (vérifiés chez Twilio) ; l'agent lance l'appel depuis le dossier,
 * son téléphone sonne, puis le client ; à la fin, l'appel est noté seul dans le dossier (issue,
 * durée). Rappels de Twilio signés (X-Twilio-Signature), rejoués sans doublon.
 */
@BackendE2ETest
@TestPropertySource(properties = "atlas.consent.public-base-url=https://atlas.test")
class VoiceCallBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-VOIX";
    // Identifiant de compte factice, assemblé pour ne pas ressembler à un vrai dans le source.
    private static final String SID = "AC" + "0123456789abcdef".repeat(2);
    private static final String TOKEN = "twilio-auth-token-secret";
    private static final String CONFIG = "/api/v1/integrations/voice/config";

    @Autowired private TwilioVoiceClient twilio;
    @Autowired private UserProfileRepository profiles;
    @Autowired private OrgScope orgScope;
    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;

    private HttpServer fake;
    private final List<String> calls = new CopyOnWriteArrayList<>();

    @BeforeEach
    void fakeTwilio() throws IOException {
        fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fake.createContext("/", this::handle);
        fake.start();
        twilio.setBaseUrl("http://127.0.0.1:" + fake.getAddress().getPort());
    }

    @AfterEach
    void stop() {
        fake.stop(0);
        twilio.setBaseUrl("http://127.0.0.1:9");
    }

    private void handle(HttpExchange x) throws IOException {
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String auth = x.getRequestHeaders().getFirst("Authorization");
        String expected =
                "Basic "
                        + Base64.getEncoder()
                                .encodeToString(
                                        (SID + ":" + TOKEN).getBytes(StandardCharsets.UTF_8));
        calls.add(
                x.getRequestMethod()
                        + " "
                        + x.getRequestURI()
                        + " "
                        + URLDecoder.decode(body, StandardCharsets.UTF_8));
        String out;
        int code = 200;
        if (!expected.equals(auth)) {
            code = 401;
            out = "{\"code\":20003,\"message\":\"Authenticate\"}";
        } else if (x.getRequestURI().getPath().endsWith("/IncomingPhoneNumbers.json")) {
            boolean ours =
                    x.getRequestURI().getQuery().contains("%2B212522001122")
                            || x.getRequestURI().getQuery().contains("+212522001122");
            out =
                    ours
                            ? "{\"incoming_phone_numbers\":[{\"phone_number\":\"+212522001122\",\"friendly_name\":\"Agence Voix\",\"capabilities\":{\"voice\":true}}]}"
                            : "{\"incoming_phone_numbers\":[]}";
        } else if (x.getRequestURI().getPath().endsWith("/Calls.json")) {
            code = 201;
            out = "{\"sid\":\"CA" + calls.size() + "\",\"status\":\"queued\"}";
        } else {
            code = 404;
            out = "{}";
        }
        byte[] b = out.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(code, b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String role, String sub) {
        return b.header(TENANT_HEADER, ORG).with(asUser(ORG, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Signature Twilio : HMAC-SHA1 de l'adresse appelée suivie des paramètres triés. */
    static String sign(String url, Map<String, String> params, String token) throws Exception {
        StringBuilder s = new StringBuilder(url);
        new TreeMap<>(params).forEach((k, v) -> s.append(k).append(v));
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(token.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
        return Base64.getEncoder()
                .encodeToString(mac.doFinal(s.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private ResultActions twilioPosts(String path, Map<String, String> params, String token)
            throws Exception {
        MockHttpServletRequestBuilder b =
                post(path)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(
                                "X-Twilio-Signature",
                                sign("https://atlas.test" + path, params, token));
        params.forEach(b::param);
        return mockMvc.perform(b);
    }

    private void configure() throws Exception {
        send(
                        as(put(CONFIG), "ADMIN", "admin-voix"),
                        Map.of(
                                "accountSid",
                                SID,
                                "authToken",
                                TOKEN,
                                "callerNumber",
                                "0522 00 11 22"))
                .andExpect(status().isOk());
    }

    private void agentPhone(String agent, String phone) {
        orgScope.run(
                ORG,
                () -> {
                    UserProfileEntity p = new UserProfileEntity();
                    p.setOrgId(ORG);
                    p.setUserId(agent);
                    p.setPhone(phone);
                    p.setCreatedAt(LocalDateTime.now());
                    p.setUpdatedAt(LocalDateTime.now());
                    profiles.save(p);
                });
    }

    private long dossier(String phone) throws Exception {
        java.util.HashMap<String, Object> body =
                new java.util.HashMap<>(
                        Map.of("leadName", "Samira Bennani", "caseType", "CRM_LEAD_BUY"));
        if (phone != null) body.put("leadPhone", phone);
        return json(send(as(post("/api/v1/dossiers"), "ADMIN", "admin-voix"), body)
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    @Test
    void theAdminRegistersTheAgencysTwilioNumber_checkedAtTwilio() throws Exception {
        mockMvc.perform(as(get(CONFIG), "ADMIN", "admin-voix"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false));
        send(
                        as(put(CONFIG), "AGENT", "agent-voix"),
                        Map.of("accountSid", SID, "authToken", TOKEN, "callerNumber", "0522001122"))
                .andExpect(status().isForbidden());
        send(
                        as(put(CONFIG), "ADMIN", "admin-voix"),
                        Map.of(
                                "accountSid",
                                SID,
                                "authToken",
                                "faux",
                                "callerNumber",
                                "0522001122"))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("Twilio refuse")));
        send(
                        as(put(CONFIG), "ADMIN", "admin-voix"),
                        Map.of("accountSid", SID, "authToken", TOKEN, "callerNumber", "0522999999"))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("n'appartient pas")));
        send(
                        as(put(CONFIG), "ADMIN", "admin-voix"),
                        Map.of(
                                "accountSid",
                                "pas-un-sid",
                                "authToken",
                                TOKEN,
                                "callerNumber",
                                "0522001122"))
                .andExpect(status().isBadRequest());
        String body =
                send(
                                as(put(CONFIG), "ADMIN", "admin-voix"),
                                Map.of(
                                        "accountSid",
                                        SID,
                                        "authToken",
                                        TOKEN,
                                        "callerNumber",
                                        "0522 00 11 22"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.configured").value(true))
                        .andExpect(jsonPath("$.enabled").value(true))
                        .andExpect(jsonPath("$.callerNumber").value("+212522001122"))
                        .andExpect(jsonPath("$.accountSid").value("AC01…cdef"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain(TOKEN);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT auth_token_encrypted FROM voice_provider_config WHERE org_id = ?",
                                String.class,
                                ORG))
                .doesNotContain(TOKEN);
        // Les agents savent si l'appel par Atlas est possible, sans rien d'autre.
        mockMvc.perform(as(get("/api/v1/voice-calls/availability"), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.agentPhone").value(false));
        mockMvc.perform(as(delete(CONFIG), "ADMIN", "admin-voix"))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(get("/api/v1/voice-calls/availability"), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void anAgentCallsAClient_theAnsweredCallIsLoggedOnce() throws Exception {
        long d = dossier("0661 22 33 44");
        mockMvc.perform(as(post("/api/v1/dossiers/" + d + "/calls/dial"), "AGENT", "agent-voix"))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("VOICE_NOT_CONFIGURED")));
        configure();
        mockMvc.perform(as(post("/api/v1/dossiers/" + d + "/calls/dial"), "AGENT", "agent-voix"))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.startsWith("AGENT_PHONE_REQUIRED")));
        agentPhone("agent-voix", "0600 11 22 33");
        long noPhone = dossier(null);
        mockMvc.perform(
                        as(
                                post("/api/v1/dossiers/" + noPhone + "/calls/dial"),
                                "AGENT",
                                "agent-voix"))
                .andExpect(status().isBadRequest());

        JsonNode call =
                json(
                        mockMvc.perform(
                                        as(
                                                post("/api/v1/dossiers/" + d + "/calls/dial"),
                                                "AGENT",
                                                "agent-voix"))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.status").value("RINGING_AGENT")));
        long id = call.get("id").asLong();
        String create =
                calls.stream().filter(c -> c.contains("/Calls.json")).findFirst().orElseThrow();
        assertThat(create)
                .contains("To=+212600112233")
                .contains("From=+212522001122")
                .contains("https://atlas.test/api/v1/webhooks/twilio/voice/");
        String token = create.replaceAll(".*/api/v1/webhooks/twilio/voice/([^/]+)/twiml.*", "$1");
        String base = "/api/v1/webhooks/twilio/voice/" + token;

        // Instructions demandées par Twilio quand l'agent décroche : appeler le client.
        twilioPosts(
                        base + "/twiml",
                        Map.of("CallSid", "CA1", "CallStatus", "in-progress"),
                        "mauvais-jeton")
                .andExpect(status().isForbidden());
        String twiml =
                twilioPosts(
                                base + "/twiml",
                                Map.of("CallSid", "CA1", "CallStatus", "in-progress"),
                                TOKEN)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(twiml)
                .contains("<Dial callerId=\"+212522001122\"")
                .contains("<Number>+212661223344</Number>")
                .contains("action=\"https://atlas.test" + base + "/dial-status\"")
                .doesNotContain("record");

        // Fin de l'appel avec le client : 2 min 05 → 3 min, noté au nom de l'agent, une seule fois.
        Map<String, String> done =
                Map.of("CallSid", "CA1", "DialCallStatus", "completed", "DialCallDuration", "125");
        twilioPosts(base + "/dial-status", done, TOKEN).andExpect(status().isOk());
        twilioPosts(base + "/dial-status", done, TOKEN).andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/dossiers/" + d + "/calls"), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].outcome").value("ANSWERED"))
                .andExpect(jsonPath("$[0].durationMinutes").value(3))
                .andExpect(jsonPath("$[0].direction").value("OUTBOUND"))
                .andExpect(jsonPath("$[0].note").value("Appel passé par Atlas (Twilio)."));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT created_by FROM activity WHERE dossier_id = ? AND type = 'CALL_LOGGED'",
                                String.class,
                                d))
                .isEqualTo("agent-voix");
        mockMvc.perform(as(get("/api/v1/voice-calls/" + id), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.status").value("ENDED"))
                .andExpect(jsonPath("$.outcome").value("ANSWERED"));

        // Client injoignable.
        long id2 =
                json(mockMvc.perform(
                                        as(
                                                post("/api/v1/dossiers/" + d + "/calls/dial"),
                                                "AGENT",
                                                "agent-voix"))
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        String token2 =
                calls.stream()
                        .filter(c -> c.contains("/Calls.json"))
                        .reduce((a, b) -> b)
                        .orElseThrow()
                        .replaceAll(".*/api/v1/webhooks/twilio/voice/([^/]+)/twiml.*", "$1");
        twilioPosts(
                        "/api/v1/webhooks/twilio/voice/" + token2 + "/dial-status",
                        Map.of(
                                "CallSid",
                                "CA2",
                                "DialCallStatus",
                                "no-answer",
                                "DialCallDuration",
                                "0"),
                        TOKEN)
                .andExpect(status().isOk());
        mockMvc.perform(as(get("/api/v1/voice-calls/" + id2), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.outcome").value("NO_ANSWER"));

        // L'agent n'a pas décroché : rien n'est noté.
        long id3 =
                json(mockMvc.perform(
                                        as(
                                                post("/api/v1/dossiers/" + d + "/calls/dial"),
                                                "AGENT",
                                                "agent-voix"))
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        String token3 =
                calls.stream()
                        .filter(c -> c.contains("/Calls.json"))
                        .reduce((a, b) -> b)
                        .orElseThrow()
                        .replaceAll(".*/api/v1/webhooks/twilio/voice/([^/]+)/twiml.*", "$1");
        twilioPosts(
                        "/api/v1/webhooks/twilio/voice/" + token3 + "/status",
                        Map.of("CallSid", "CA3", "CallStatus", "no-answer"),
                        TOKEN)
                .andExpect(status().is2xxSuccessful());
        mockMvc.perform(as(get("/api/v1/voice-calls/" + id3), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.status").value("AGENT_UNREACHED"));
        mockMvc.perform(as(get("/api/v1/dossiers/" + d + "/calls"), "AGENT", "agent-voix"))
                .andExpect(jsonPath("$.length()").value(2));

        // Autre agence : rien.
        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(
                        get("/api/v1/voice-calls/" + id)
                                .header(TENANT_HEADER, "ORG-AUTRE")
                                .with(asUser("ORG-AUTRE", "x", "AGENT")))
                .andExpect(status().isNotFound());
        // Jeton inconnu : refusé.
        twilioPosts("/api/v1/webhooks/twilio/voice/inconnu/dial-status", done, TOKEN)
                .andExpect(status().isNotFound());

        agencies.readOnly(ORG);
        mockMvc.perform(as(post("/api/v1/dossiers/" + d + "/calls/dial"), "AGENT", "agent-voix"))
                .andExpect(status().isPaymentRequired());
    }

    @Autowired private jakarta.persistence.EntityManager entityManager;
}
