package com.example.backend.publicapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.repository.ApiKeyRepository;
import com.example.backend.service.ApiKeyService;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-20, lot 3.1 : portée et limite de débit propres à chaque clé d'API (EX-API-014, EX-API-015,
 * CA-API-005), réglées par l'administrateur dans Paramètres → Accès API.
 */
@BackendE2ETest
class PublicApiKeyLimitsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-API-LIMITS";
    private static final String NETWORK_ORG = "ORG-API-LIMITS-RESEAU";
    private static final String OTHER = "ORG-API-LIMITS-B";
    private static final String KEYS = "/api/v1/developer/api-keys";

    @Autowired private ApiKeyService apiKeys;
    @Autowired private ApiKeyRepository keyRepository;
    @Autowired private AgencySubscriptionRepository subscriptions;

    @AfterEach
    void cleanUp() {
        for (String org : new String[] {ORG, NETWORK_ORG, OTHER}) {
            keyRepository.deleteAll(keyRepository.findByOrgId(org));
            subscriptions.findByOrgId(org).ifPresent(subscriptions::delete);
        }
    }

    private ResultActions asAdmin(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req,
            String org)
            throws Exception {
        return mockMvc.perform(req.header("X-Org-Id", org).with(asUser(org, "admin-api", "ADMIN")));
    }

    private JsonNode createKey(String org, Map<String, Object> body) throws Exception {
        String json =
                asAdmin(
                                post(KEYS)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(body)),
                                org)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(json);
    }

    @Test
    void aKeyHasItsOwnLimit_andEveryAnswerTellsTheLimitAndWhatIsLeft() throws Exception {
        JsonNode key = createKey(ORG, Map.of("name", "Formulaire du site", "requestsPerMinute", 3));
        assertThat(key.get("requestsPerMinute").asInt()).isEqualTo(3);
        assertThat(key.get("scopes").asText()).isEqualTo("READ");
        assertThat(key.get("canWrite").asBoolean()).isFalse();
        String plain = key.get("plainTextKey").asText();

        for (int left = 2; left >= 0; left--) {
            mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", plain))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-RateLimit-Limit", "3"))
                    .andExpect(header().string("X-RateLimit-Remaining", String.valueOf(left)));
        }

        // CA-API-005 : au-delà, 429 avec le délai avant le prochain appel permis.
        String retry =
                mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", plain))
                        .andExpect(status().isTooManyRequests())
                        .andExpect(header().string("X-RateLimit-Limit", "3"))
                        .andExpect(header().string("X-RateLimit-Remaining", "0"))
                        .andExpect(jsonPath("$.error").value("RATE_LIMITED"))
                        .andReturn()
                        .getResponse()
                        .getHeader("Retry-After");
        assertThat(Integer.parseInt(retry)).isBetween(1, 60);
    }

    @Test
    void anOldKeyWithoutItsOwnLimit_keepsTheLimitOfItsTier() throws Exception {
        String plain =
                apiKeys.createApiKey(ORG, "Ancienne", null, ApiKeyEntity.ApiTier.PRO, null, null)
                        .getPlainTextKey();
        mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", plain))
                .andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Limit", "600"))
                .andExpect(header().string("X-RateLimit-Remaining", "599"));
    }

    @Test
    void theDefaultLimitIs60_600ForTheNetworkPlan_andNoKeyGoesAbove() throws Exception {
        assertThat(createKey(ORG, Map.of("name", "Par défaut")).get("requestsPerMinute").asInt())
                .isEqualTo(60);
        asAdmin(get(KEYS + "/limits"), ORG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ceiling").value(60));
        asAdmin(
                        post(KEYS)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Trop\",\"requestsPerMinute\":61}"),
                        ORG)
                .andExpect(status().isBadRequest());

        AgencySubscriptionEntity sub = new AgencySubscriptionEntity();
        sub.setOrgId(NETWORK_ORG);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setPlan(Plan.RESEAU);
        sub.setBillingPeriod(BillingPeriod.MONTHLY);
        sub.setTrialEndsAt(LocalDateTime.now().minusDays(10));
        sub.setPaidUntil(LocalDateTime.now().plusDays(20));
        subscriptions.save(sub);

        asAdmin(get(KEYS + "/limits"), NETWORK_ORG).andExpect(jsonPath("$.ceiling").value(600));
        assertThat(
                        createKey(NETWORK_ORG, Map.of("name", "Réseau"))
                                .get("requestsPerMinute")
                                .asInt())
                .isEqualTo(600);
        asAdmin(
                        post(KEYS)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Trop\",\"requestsPerMinute\":601}"),
                        NETWORK_ORG)
                .andExpect(status().isBadRequest());
    }

    @Test
    void theAdminChangesScopeAndLimit_ofItsOwnKeysOnly() throws Exception {
        JsonNode key = createKey(ORG, Map.of("name", "Zapier", "scopes", "READ,WRITE"));
        assertThat(key.get("canWrite").asBoolean()).isTrue();
        long id = key.get("id").asLong();

        asAdmin(
                        patch(KEYS + "/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopes\":\"READ\",\"requestsPerMinute\":10}"),
                        ORG)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scopes").value("READ"))
                .andExpect(jsonPath("$.canWrite").value(false))
                .andExpect(jsonPath("$.requestsPerMinute").value(10));

        // La nouvelle limite s'applique dès l'appel suivant.
        mockMvc.perform(
                        get("/api/public/v1/dossiers")
                                .header("X-API-Key", key.get("plainTextKey").asText()))
                .andExpect(header().string("X-RateLimit-Limit", "10"));

        asAdmin(
                        patch(KEYS + "/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopes\":\"ADMIN\"}"),
                        ORG)
                .andExpect(status().isBadRequest());

        // Une autre agence ne la trouve pas ; un agent n'y a pas accès.
        asAdmin(
                        patch(KEYS + "/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopes\":\"READ,WRITE\"}"),
                        OTHER)
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        patch(KEYS + "/" + id)
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "agent-api", "PRO"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopes\":\"READ,WRITE\"}"))
                .andExpect(status().isForbidden());

        ApiKeyEntity stored = keyRepository.findById(id).orElseThrow();
        assertThat(stored.getScopes()).isEqualTo("READ");
        assertThat(stored.getRequestsPerMinute()).isEqualTo(10);
    }

    @Test
    void aRevokedKeyCannotBeChanged() throws Exception {
        long id = createKey(ORG, Map.of("name", "Révoquée")).get("id").asLong();
        apiKeys.revokeApiKey(id, ORG);
        asAdmin(
                        patch(KEYS + "/" + id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"scopes\":\"READ,WRITE\"}"),
                        ORG)
                .andExpect(status().isNotFound());
    }
}
