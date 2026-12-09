package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.ApiUsageEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.ApiUsageRepository;
import com.example.backend.service.ApiKeyService;
import com.example.backend.service.ApiUsageTrackingService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Statistiques d'utilisation de l'API publique de l'agence (Paramètres → Accès API) : appels,
 * erreurs, refus par la limite, temps de réponse, par jour, par route et par clé.
 */
@BackendE2ETest
class ApiUsageStatsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-API-STATS";
    private static final String OTHER = "ORG-API-STATS-B";

    @Autowired private ApiKeyService apiKeys;
    @Autowired private ApiUsageRepository usages;
    @Autowired private ApiUsageTrackingService tracking;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    private JsonNode stats(String org, int days) throws Exception {
        String body =
                mockMvc.perform(
                                get("/api/v1/developer/usage")
                                        .param("days", String.valueOf(days))
                                        .header("X-Org-Id", org)
                                        .with(asUser(org, "admin-stats", "ADMIN")))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body);
    }

    @Test
    void callsAreCountedByDayRouteAndKey_withRoutesGroupedByPattern() throws Exception {
        Dossier d =
                testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("Lead API").persist();
        String key =
                apiKeys.createApiKey(
                                ORG, "Site vitrine", null, ApiKeyEntity.ApiTier.FREE, null, null)
                        .getPlainTextKey();

        mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", key))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", key))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/public/v1/dossiers/" + d.getId()).header("X-API-Key", key))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/public/v1/dossiers/999999999").header("X-API-Key", key))
                .andExpect(status().isNotFound());

        // Hier : des appels refusés par la limite de la clé.
        Long keyId =
                apiKeys.getApiKeysByOrg(ORG).stream()
                        .filter(k -> "Site vitrine".equals(k.getName()))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        ApiUsageEntity y = new ApiUsageEntity();
        y.setOrgId(ORG);
        y.setApiKeyId(keyId);
        y.setUsageDate(LocalDate.now().minusDays(1));
        y.setEndpoint("GET /api/public/v1/dossiers");
        y.setRequestCount(5L);
        y.setSuccessCount(2L);
        y.setErrorCount(3L);
        y.setRateLimitedCount(3L);
        y.setAvgResponseTimeMs(20.0);
        usages.save(y);

        JsonNode s = stats(ORG, 7);
        assertThat(s.get("days").asInt()).isEqualTo(7);
        assertThat(s.at("/totals/requests").asLong()).isEqualTo(9);
        assertThat(s.at("/totals/errors").asLong()).isEqualTo(4);
        assertThat(s.at("/totals/rateLimited").asLong()).isEqualTo(3);
        assertThat(s.at("/totals/avgResponseMs").isNumber()).isTrue();

        // Un point par jour, du plus ancien à aujourd'hui, jours sans appel à zéro.
        assertThat(s.get("daily")).hasSize(7);
        assertThat(s.at("/daily/6/date").asText()).isEqualTo(LocalDate.now().toString());
        assertThat(s.at("/daily/6/requests").asLong()).isEqualTo(4);
        assertThat(s.at("/daily/5/requests").asLong()).isEqualTo(5);
        assertThat(s.at("/daily/5/rateLimited").asLong()).isEqualTo(3);
        assertThat(s.at("/daily/0/requests").asLong()).isZero();

        // Routes regroupées par modèle (pas une ligne par identifiant), les plus appelées d'abord.
        JsonNode routes = s.get("endpoints");
        assertThat(routes.get(0).get("endpoint").asText()).isEqualTo("GET /api/public/v1/dossiers");
        assertThat(routes.get(0).get("requests").asLong()).isEqualTo(7);
        assertThat(routes.get(1).get("endpoint").asText())
                .isEqualTo("GET /api/public/v1/dossiers/{id}");
        assertThat(routes.get(1).get("requests").asLong()).isEqualTo(2);
        assertThat(routes.get(1).get("errors").asLong()).isEqualTo(1);

        JsonNode k = s.get("keys").get(0);
        assertThat(k.get("name").asText()).isEqualTo("Site vitrine");
        assertThat(k.get("tier").asText()).isEqualTo("FREE");
        assertThat(k.get("limitPerMinute").asInt()).isEqualTo(60);
        assertThat(k.get("requests").asLong()).isEqualTo(9);
        assertThat(k.get("rateLimited").asLong()).isEqualTo(3);
        assertThat(k.get("lastUsedAt").isNull()).isFalse();

        // Une autre agence ne voit que les siens.
        JsonNode other = stats(OTHER, 7);
        assertThat(other.at("/totals/requests").asLong()).isZero();
        assertThat(other.get("keys")).isEmpty();
    }

    @Test
    void aRefusalByTheLimit_isCountedApart() {
        String key =
                apiKeys.createApiKey(ORG, "Limite", null, ApiKeyEntity.ApiTier.FREE, null, null)
                        .getPlainTextKey();
        assertThat(key).isNotBlank();
        Long keyId =
                apiKeys.getApiKeysByOrg(ORG).stream()
                        .filter(x -> "Limite".equals(x.getName()))
                        .findFirst()
                        .orElseThrow()
                        .getId();
        tracking.trackApiUsage(keyId, ORG, "GET /api/public/v1/dossiers", 429, 1.0);
        tracking.trackApiUsage(keyId, ORG, "GET /api/public/v1/dossiers", 200, 3.0);
        ApiUsageEntity row =
                usages.findByApiKeyIdAndUsageDateAndEndpoint(
                                keyId, LocalDate.now(), "GET /api/public/v1/dossiers")
                        .orElseThrow();
        assertThat(row.getRequestCount()).isEqualTo(2);
        assertThat(row.getErrorCount()).isEqualTo(1);
        assertThat(row.getRateLimitedCount()).isEqualTo(1);
        assertThat(row.getAvgResponseTimeMs()).isEqualTo(2.0);
    }

    @Test
    void onlyTheAdmin_andOnlyKnownPeriods() throws Exception {
        mockMvc.perform(
                        get("/api/v1/developer/usage")
                                .param("days", "30")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "agent-stats", "AGENT")))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        get("/api/v1/developer/usage")
                                .param("days", "5")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "admin-stats", "ADMIN")))
                .andExpect(status().isBadRequest());
        // Lecture seule : une lecture reste permise. Pas de module dédié (Accès API).
        assertThat(stats(ORG, 90).get("daily")).hasSize(90);
        assertThat(stats(ORG, 30).get("daily")).hasSize(30);
    }
}
