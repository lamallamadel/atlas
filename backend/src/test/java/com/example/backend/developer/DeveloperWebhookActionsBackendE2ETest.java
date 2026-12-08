package com.example.backend.developer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.service.WebhookService;
import com.example.backend.support.AgencyStates;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : webhooks sortants d'une agence ({@code /api/v1/developer/webhooks}). Administrateur de
 * l'agence. Le serveur appelle l'URL donnée : elle ne peut pas viser le réseau interne (boucle
 * locale, réseau privé, métadonnées du cloud), ni à la création ni à l'envoi. Pas de module.
 */
@BackendE2ETest
class DeveloperWebhookActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-HOOK-A";
    private static final String B = "ORG-HOOK-B";
    private static final String BASE = "/api/v1/developer/webhooks";
    private static final String PUBLIC_URL = "https://93.184.216.34/atlas";

    @Autowired private AgencyStates agencies;
    @Autowired private WebhookSubscriptionRepository subscriptions;
    @Autowired private WebhookService webhooks;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> hook(String url) {
        return Map.of("name", "CRM externe", "url", url, "eventType", "dossier.won");
    }

    private long create(String org) throws Exception {
        return objectMapper
                .readTree(
                        send(as(post(BASE), org, "ADMIN"), hook(PUBLIC_URL))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .get("id")
                .asLong();
    }

    private WebhookSubscriptionEntity.WebhookStatus stored(long id) {
        entityManager.flush();
        entityManager.clear();
        return subscriptions.findById(id).orElseThrow().getStatus();
    }

    @Test
    void theAdminSubscribesPausesAndRemovesAWebhook() throws Exception {
        long id = create(A);
        send(as(patch(BASE + "/" + id + "/status"), A, "ADMIN"), Map.of("status", "PAUSED"))
                .andExpect(status().isNoContent());
        assertThat(stored(id)).isEqualTo(WebhookSubscriptionEntity.WebhookStatus.PAUSED);

        mockMvc.perform(as(delete(BASE + "/" + id), A, "ADMIN")).andExpect(status().isNoContent());
        entityManager.flush();
        entityManager.clear();
        assertThat(subscriptions.findById(id)).isEmpty();
    }

    @Test
    void aWebhookCannotTargetTheInternalNetwork() throws Exception {
        for (String url :
                List.of(
                        "http://localhost:8080/api/v1/admin",
                        "http://127.0.0.1:9200/_bulk",
                        "http://10.0.0.5/hook",
                        "http://192.168.1.10/hook",
                        "http://172.16.0.1/hook",
                        "http://169.254.169.254/latest/meta-data",
                        "http://0.0.0.0/hook",
                        "http://[::1]/hook",
                        "ftp://93.184.216.34/hook",
                        "https:///sans-hote")) {
            send(as(post(BASE), A, "ADMIN"), hook(url)).andExpect(status().isBadRequest());
        }
        entityManager.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM webhook_subscription WHERE org_id = ?",
                                Integer.class,
                                A))
                .isZero();
    }

    @Test
    void anInternalTargetIsNeverCalledEvenIfStoredBeforehand() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    hits.incrementAndGet();
                    exchange.sendResponseHeaders(200, -1);
                    exchange.close();
                });
        server.start();
        try {
            WebhookSubscriptionEntity s = new WebhookSubscriptionEntity();
            s.setOrgId(A);
            s.setName("Ancienne");
            s.setUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/interne");
            s.setEventType("dossier.won");
            s.setSecret("secret");
            s.setRetryPolicy(new WebhookSubscriptionEntity.RetryPolicy());
            subscriptions.saveAndFlush(s);

            webhooks.triggerWebhookForOrg(A, "dossier.won", Map.of("dossierId", 1));
            entityManager.flush();

            assertThat(hits.get()).as("aucun appel vers la boucle locale").isZero();
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT error_message FROM webhook_delivery WHERE org_id = ?",
                                    String.class,
                                    A))
                    .contains("WEBHOOK_TARGET_REFUSED");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void invalidOrUnknownStatusChangesAreRefused() throws Exception {
        long id = create(A);
        send(as(patch(BASE + "/" + id + "/status"), A, "ADMIN"), Map.of("status", "PEUT-ETRE"))
                .andExpect(status().isBadRequest());
        send(as(patch(BASE + "/" + id + "/status"), A, "ADMIN"), Map.of())
                .andExpect(status().isBadRequest());
        send(as(patch(BASE + "/999999/status"), A, "ADMIN"), Map.of("status", "PAUSED"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/999999"), A, "ADMIN")).andExpect(status().isNotFound());
        send(as(post(BASE), A, "ADMIN"), Map.of("name", "Sans URL", "eventType", "x"))
                .andExpect(status().isBadRequest());
        assertThat(stored(id)).isEqualTo(WebhookSubscriptionEntity.WebhookStatus.ACTIVE);
    }

    @Test
    void anotherAgencyOrAMemberCannotTouchTheWebhooks() throws Exception {
        long id = create(A);
        entityManager.flush();
        entityManager.clear();

        send(as(patch(BASE + "/" + id + "/status"), B, "ADMIN"), Map.of("status", "PAUSED"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(delete(BASE + "/" + id), B, "ADMIN")).andExpect(status().isNotFound());
        for (String role : List.of("AGENT", "MANAGER")) {
            send(as(post(BASE), A, role), hook(PUBLIC_URL)).andExpect(status().isForbidden());
            send(as(patch(BASE + "/" + id + "/status"), A, role), Map.of("status", "PAUSED"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(as(delete(BASE + "/" + id), A, role)).andExpect(status().isForbidden());
        }
        assertThat(stored(id)).isEqualTo(WebhookSubscriptionEntity.WebhookStatus.ACTIVE);
    }

    @Test
    void aReadOnlyAgencyAddsNoWebhook() throws Exception {
        long id = create(A);
        agencies.readOnly(A);
        send(as(post(BASE), A, "ADMIN"), hook(PUBLIC_URL)).andExpect(status().isPaymentRequired());
        mockMvc.perform(as(delete(BASE + "/" + id), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
    }
}
