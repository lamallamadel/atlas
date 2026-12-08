package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.service.ApiKeyService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lot T4 : {@code POST /api/public/v1/webhooks/test} livrait l'événement de test (contenu libre)
 * aux abonnements de toutes les agences, signé avec leur propre secret.
 */
@BackendE2ETest
class PublicApiWebhookTestBackendE2ETest extends BaseBackendE2ETest {

    @Autowired private ApiKeyService apiKeyService;
    @Autowired private WebhookSubscriptionRepository subscriptions;
    @Autowired private JdbcTemplate jdbc;

    private void subscribe(String org) {
        WebhookSubscriptionEntity s = new WebhookSubscriptionEntity();
        s.setOrgId(org);
        s.setName("Test " + org);
        s.setUrl("http://127.0.0.1:1/" + org);
        s.setEventType("test.event");
        s.setSecret("secret-" + org);
        s.setRetryPolicy(new WebhookSubscriptionEntity.RetryPolicy());
        subscriptions.saveAndFlush(s);
    }

    @Test
    void theTestEventOnlyReachesTheCallersOwnSubscriptions() throws Exception {
        subscribe("ORG-WH-A");
        subscribe("ORG-WH-B");
        String key =
                apiKeyService
                        .createApiKey(
                                "ORG-WH-A",
                                "test",
                                null,
                                ApiKeyEntity.ApiTier.values()[0],
                                null,
                                null)
                        .getPlainTextKey();

        mockMvc.perform(
                        post("/api/public/v1/webhooks/test")
                                .header("X-API-Key", key)
                                .header("X-Org-Id", "ORG-WH-A")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"event\":\"dossier.won\",\"forged\":true}"))
                .andExpect(status().isOk());

        List<String> reached =
                jdbc.queryForList(
                        "SELECT DISTINCT org_id FROM webhook_delivery WHERE event_type = 'test.event'",
                        String.class);
        assertThat(reached).containsExactly("ORG-WH-A");
    }
}
