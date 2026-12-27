package com.example.backend.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.controller.WhatsAppWebhookController;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot 3 bis : l'administrateur saisit la configuration WhatsApp de l'agence. Meta est remplacé par
 * un faux serveur Graph local ; on vérifie le contrôle préalable, le chiffrement en base, la
 * non-restitution des secrets et l'abonnement du webhook.
 */
@BackendE2ETest
class WhatsAppConfigBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "wa-config-agence";
    private static final String OTHER = "wa-config-autre";
    private static final String BASE = "/api/v1/integrations/whatsapp/config";
    private static final String TOKEN = "EAAGm0PX4ZCpsBAJZBexample1234567890abcdef";
    private static final String SECRET = "0123456789abcdef0123456789ABCDEF";

    @Autowired private WhatsAppMetaClient metaClient;
    @Autowired private WhatsAppProviderConfigRepository configs;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private SecretsEncryption encryption;
    @Autowired private com.example.backend.repository.WebhookSubscriptionRepository webhooks;
    @Autowired private WhatsAppWebhookController webhook;

    private HttpServer graph;
    private String previousBaseUrl;
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    private volatile int graphStatus = 200;
    private volatile String graphBody =
            "{\"display_phone_number\":\"+212 6 61 23 45 67\",\"verified_name\":\"Agence du"
                    + " Port\",\"quality_rating\":\"GREEN\",\"id\":\"106540352242922\"}";

    @BeforeEach
    void fakeGraph() throws Exception {
        graph = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        graph.createContext(
                "/",
                exchange -> {
                    authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
                    byte[] body = graphBody.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(graphStatus, body.length);
                    exchange.getResponseBody().write(body);
                    exchange.close();
                });
        graph.start();
        previousBaseUrl = metaClient.baseUrl();
        metaClient.setBaseUrl("http://127.0.0.1:" + graph.getAddress().getPort() + "/v25.0");
    }

    @AfterEach
    void cleanUp() {
        graph.stop(0);
        metaClient.setBaseUrl(previousBaseUrl);
        jdbc.update("DELETE FROM whatsapp_provider_config WHERE org_id IN (?, ?)", ORG, OTHER);
        ReflectionTestUtils.setField(webhook, "verifyTokenExpected", "");
    }

    private <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B b, String role) {
        return b.header(TENANT_HEADER, ORG).with(jwtAs(ORG, "u-" + role.toLowerCase(), role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private static Map<String, String> form(String phoneId, String token, String secret) {
        java.util.HashMap<String, String> m = new java.util.HashMap<>();
        m.put("phoneNumberId", phoneId);
        m.put("businessAccountId", "102290129340398");
        m.put("accessToken", token);
        m.put("appSecret", secret);
        return m;
    }

    private JsonNode saved() throws Exception {
        return objectMapper.readTree(
                send(as(put(BASE), "ADMIN"), form("106540352242922", " " + TOKEN + "\n", SECRET))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void onlyTheAdministratorReachesTheConfiguration() throws Exception {
        mockMvc.perform(as(get(BASE), "MANAGER")).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE), "PRO")).andExpect(status().isForbidden());
        mockMvc.perform(as(get(BASE), "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(
                        jsonPath("$.webhookUrl")
                                .value("http://localhost:4200/api/v1/webhooks/whatsapp/inbound"));
    }

    @Test
    void aConfigurationIsCheckedWithMetaThenStoredEncryptedAndNeverReturned() throws Exception {
        JsonNode view = saved();

        assertThat(view.get("configured").asBoolean()).isTrue();
        assertThat(view.get("enabled").asBoolean()).isTrue();
        assertThat(view.get("displayPhoneNumber").asText()).isEqualTo("+212 6 61 23 45 67");
        assertThat(view.get("verifiedName").asText()).isEqualTo("Agence du Port");
        assertThat(view.get("qualityRating").asText()).isEqualTo("GREEN");
        assertThat(view.get("hasAccessToken").asBoolean()).isTrue();
        assertThat(view.get("hasAppSecret").asBoolean()).isTrue();
        assertThat(view.get("verifyToken").asText()).matches("[A-Za-z0-9_-]{43}");
        String json = view.toString();
        assertThat(json).doesNotContain(TOKEN).doesNotContain(SECRET.toLowerCase());
        // Le jeton collé avec des espaces part nettoyé vers Meta.
        assertThat(authorizations).containsExactly("Bearer " + TOKEN);

        // En base : chiffré, jamais en clair ; relu en clair par l'application.
        Map<String, Object> raw =
                jdbc.queryForMap(
                        "SELECT api_key_encrypted, webhook_secret_encrypted, api_secret_encrypted"
                                + " FROM whatsapp_provider_config WHERE org_id = ?",
                        ORG);
        assertThat((String) raw.get("api_key_encrypted"))
                .isNotEqualTo(TOKEN)
                .doesNotContain("EAAG");
        assertThat((String) raw.get("webhook_secret_encrypted")).isNotEqualToIgnoringCase(SECRET);
        assertThat((String) raw.get("api_secret_encrypted"))
                .isNotEqualTo(view.get("verifyToken").asText());
        WhatsAppProviderConfig config = configs.findByOrgId(ORG).orElseThrow();
        assertThat(config.getApiKeyEncrypted()).isEqualTo(TOKEN);
        assertThat(config.getWebhookSecretEncrypted()).isEqualTo(SECRET.toLowerCase());

        // La vue d'ensemble montre le numéro confirmé par Meta.
        mockMvc.perform(as(get("/api/v1/integrations"), "ADMIN"))
                .andExpect(jsonPath("$.whatsapp.state").value("CONNECTED"))
                .andExpect(jsonPath("$.whatsapp.phone").value("+212 6 61 23 45 67"));
    }

    @Test
    void nothingIsStoredWhenMetaRefusesTheToken() throws Exception {
        graphStatus = 401;
        graphBody = "{\"error\":{\"message\":\"Invalid OAuth access token.\",\"code\":190}}";

        send(as(put(BASE), "ADMIN"), form("106540352242922", TOKEN, SECRET))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("jeton d'accès")));
        assertThat(configs.findByOrgId(ORG)).isEmpty();
    }

    @Test
    void malformedValuesAreRefusedBeforeCallingMeta() throws Exception {
        send(as(put(BASE), "ADMIN"), form("+212 661", TOKEN, SECRET))
                .andExpect(status().isBadRequest());
        send(as(put(BASE), "ADMIN"), form("106540352242922", TOKEN, "pas-une-cle"))
                .andExpect(status().isBadRequest());
        send(as(put(BASE), "ADMIN"), form("106540352242922", null, SECRET))
                .andExpect(status().isBadRequest());
        send(as(put(BASE), "ADMIN"), form("106540352242922", TOKEN, null))
                .andExpect(status().isBadRequest());
        assertThat(authorizations).isEmpty();
        send(as(put(BASE), "MANAGER"), form("106540352242922", TOKEN, SECRET))
                .andExpect(status().isForbidden());
    }

    @Test
    void emptySecretsKeepTheStoredOnesAndTheCheckUsesTheStoredToken() throws Exception {
        String verify = saved().get("verifyToken").asText();
        authorizations.clear();
        graphBody =
                "{\"display_phone_number\":\"+212 6 61 23 45 67\",\"verified_name\":\"Agence du"
                        + " Port\",\"quality_rating\":\"YELLOW\"}";

        send(as(put(BASE), "ADMIN"), form("106540352242922", "", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qualityRating").value("YELLOW"))
                .andExpect(jsonPath("$.verifyToken").value(verify));
        assertThat(authorizations).containsExactly("Bearer " + TOKEN);
        assertThat(configs.findByOrgId(ORG).orElseThrow().getWebhookSecretEncrypted())
                .isEqualTo(SECRET.toLowerCase());

        graphBody = "{\"display_phone_number\":\"+212 6 61 23 45 67\",\"quality_rating\":\"RED\"}";
        mockMvc.perform(as(post(BASE + "/test"), "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qualityRating").value("RED"));
    }

    @Test
    void aNumberServesOneAgencyOnly() throws Exception {
        saved();
        send(
                        put(BASE)
                                .header(TENANT_HEADER, OTHER)
                                .with(jwtAs(OTHER, "u-other", "ADMIN")),
                        form("106540352242922", TOKEN, SECRET))
                .andExpect(status().isConflict());
    }

    @Test
    void metaSubscribesTheWebhookWithTheAgencyVerifyToken() throws Exception {
        ReflectionTestUtils.setField(webhook, "verifyTokenExpected", "jeton-plateforme");
        String verify = saved().get("verifyToken").asText();
        String url = "/api/v1/webhooks/whatsapp/inbound?hub.mode=subscribe&hub.challenge=4815";

        mockMvc.perform(get(url + "&hub.verify_token=" + verify))
                .andExpect(status().isOk())
                .andExpect(content().string("4815"));
        mockMvc.perform(get(url + "&hub.verify_token=jeton-plateforme")).andExpect(status().isOk());
        mockMvc.perform(get(url + "&hub.verify_token=au-hasard")).andExpect(status().isForbidden());

        // Suspendue, l'agence ne s'abonne plus ; supprimée, elle n'apparaît plus nulle part.
        send(as(put(BASE + "/enabled"), "ADMIN"), Map.of("enabled", false))
                .andExpect(jsonPath("$.enabled").value(false));
        mockMvc.perform(get(url + "&hub.verify_token=" + verify)).andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/integrations"), "ADMIN"))
                .andExpect(jsonPath("$.whatsapp.state").value("DISABLED"));
        mockMvc.perform(as(delete(BASE), "ADMIN")).andExpect(jsonPath("$.configured").value(false));
        mockMvc.perform(as(get("/api/v1/integrations"), "ADMIN"))
                .andExpect(jsonPath("$.whatsapp.state").value("NOT_CONFIGURED"));
    }

    @Test
    void secretsStoredInClearBeforeThisLotAreEncryptedAtStartup() {
        jdbc.update(
                "INSERT INTO whatsapp_provider_config (org_id, api_key_encrypted,"
                        + " api_secret_encrypted, webhook_secret_encrypted, phone_number_id,"
                        + " enabled, created_at, updated_at) VALUES (?, ?, ?, ?, ?, TRUE,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                OTHER,
                TOKEN,
                "ancien-jeton-verif",
                SECRET,
                "999000111");

        assertThat(encryption.encryptPlaintext()).isEqualTo(3);
        assertThat(encryption.encryptPlaintext()).isZero();
        String raw =
                jdbc.queryForObject(
                        "SELECT api_key_encrypted FROM whatsapp_provider_config WHERE org_id = ?",
                        String.class,
                        OTHER);
        assertThat(raw).isNotEqualTo(TOKEN);
        WhatsAppProviderConfig legacy =
                configs.findByPhoneNumberId("999000111").stream().findFirst().orElseThrow();
        assertThat(legacy.getApiKeyEncrypted()).isEqualTo(TOKEN);
        assertThat(legacy.getWebhookSecretEncrypted()).isEqualTo(SECRET);
    }

    @Test
    void webhookSecretsAreEncrypted_andOldOnesAtStartup() {
        jdbc.update(
                "INSERT INTO webhook_subscription (org_id, name, url, event_type, status, secret,"
                        + " created_at, updated_at) VALUES (?, 'ancien', 'https://exemple.ma/h',"
                        + " 'DOSSIER_CREATED', 'ACTIVE', 'secret-en-clair', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP)",
                OTHER);
        assertThat(encryption.encryptPlaintext()).isEqualTo(1);
        assertThat(encryption.encryptPlaintext()).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT secret FROM webhook_subscription WHERE org_id = ?",
                                String.class,
                                OTHER))
                .doesNotContain("secret-en-clair");
        assertThat(webhooks.findAll())
                .filteredOn(w -> OTHER.equals(w.getOrgId()))
                .singleElement()
                .satisfies(w -> assertThat(w.getSecret()).isEqualTo("secret-en-clair"));
    }
}
