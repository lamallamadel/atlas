package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : administration de la plateforme — configuration système ({@code /api/v1/system/config}),
 * limites de débit ({@code /api/v1/admin/rate-limits}) et provisionnement d'agence ({@code
 * /api/v1/admin/provisioning}). {@code SUPER_ADMIN} seulement ; pas de module, pas d'abonnement
 * (plateforme).
 */
@BackendE2ETest
class PlatformAdministrationActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "PLATFORM";
    private static final String AGENCY = "ORG-PLATADM-A";
    private static final String CONFIG = "/api/v1/system/config";
    private static final String LIMITS = "/api/v1/admin/rate-limits";
    private static final String PROVISIONING = "/api/v1/admin/provisioning";

    @Autowired private JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    private MockHttpServletRequestBuilder platform(MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, PLATFORM)
                .with(asUser(PLATFORM, "plateforme", "SUPER_ADMIN"));
    }

    private MockHttpServletRequestBuilder agencyAdmin(MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, AGENCY).with(asUser(AGENCY, "admin-agence", "ADMIN"));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private int count(String sql, Object... args) {
        entityManager.flush();
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    // --- configuration système -------------------------------------------------------------

    @Test
    void thePlatformChangesTheSystemConfigurationAndRereadsIt() throws Exception {
        send(
                        platform(put(CONFIG + "/support.email")),
                        Map.of("key", "support.email", "value", "aide@atlas.ma"))
                .andExpect(status().isOk());
        send(
                        platform(put(CONFIG + "/network")),
                        Map.of("connectTimeout", 5000, "readTimeout", 10000))
                .andExpect(status().isOk());
        send(
                        platform(put(CONFIG + "/security")),
                        Map.of(
                                "sessionTimeout",
                                3600,
                                "passwordPolicy",
                                "12+",
                                "maxLoginAttempts",
                                5))
                .andExpect(status().isOk());
        send(platform(put(CONFIG + "/performance")), Map.of("cacheEnabled", true, "batchSize", 50))
                .andExpect(status().isOk());

        mockMvc.perform(platform(get(CONFIG + "/network")))
                .andExpect(jsonPath("$.connectTimeout").value(5000));
        mockMvc.perform(platform(get(CONFIG + "/security")))
                .andExpect(jsonPath("$.passwordPolicy").value("12+"));
        mockMvc.perform(platform(get(CONFIG + "/performance")))
                .andExpect(jsonPath("$.batchSize").value(50));
        mockMvc.perform(platform(post(CONFIG + "/reload"))).andExpect(status().isOk());
        mockMvc.perform(platform(post(CONFIG + "/reset"))).andExpect(status().isNoContent());
    }

    @Test
    void outOfRangeSettingsAreRefusedAndChangeNothing() throws Exception {
        send(platform(put(CONFIG + "/network")), Map.of("connectTimeout", 5000))
                .andExpect(status().isOk());

        send(platform(put(CONFIG + "/network")), Map.of("connectTimeout", 5))
                .andExpect(status().isBadRequest());
        send(
                        platform(put(CONFIG + "/security")),
                        Map.of("sessionTimeout", 10, "passwordPolicy", "x"))
                .andExpect(status().isBadRequest());
        send(platform(put(CONFIG + "/security")), Map.of("sessionTimeout", 3600))
                .andExpect(status().isBadRequest());
        send(platform(put(CONFIG + "/performance")), Map.of("batchSize", 0))
                .andExpect(status().isBadRequest());
        send(platform(put(CONFIG + "/legacy")), Map.of("value", "sans clé"))
                .andExpect(status().isBadRequest());
        send(platform(put(CONFIG + "/x")), Map.of("key", "x")).andExpect(status().isBadRequest());

        mockMvc.perform(platform(get(CONFIG + "/network")))
                .andExpect(jsonPath("$.connectTimeout").value(5000));
    }

    @Test
    void theSecuritySettingsAreOnlyWrittenThroughTheirRoute() throws Exception {
        // La politique de mot de passe est chiffrée par PUT /security ; l'écrire en clair par la
        // route générique la rendrait illisible.
        String key = "system.security.settings";
        send(
                        platform(put(CONFIG + "/" + key)),
                        Map.of(
                                "key",
                                key,
                                "value",
                                "{\"sessionTimeout\":3600,\"passwordPolicy\":\"en clair\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- limites de débit ---------------------------------------------------------------------

    @Test
    void thePlatformSetsChangesAndRemovesARateLimit() throws Exception {
        Map<String, Object> tier =
                Map.of("orgId", AGENCY, "tierName", "pro", "requestsPerMinute", 120);
        send(platform(post(LIMITS)), tier).andExpect(status().isCreated());
        send(platform(post(LIMITS)), tier).andExpect(status().isConflict());

        send(
                        platform(put(LIMITS + "/" + AGENCY)),
                        Map.of("orgId", AGENCY, "tierName", "pro+", "requestsPerMinute", 300))
                .andExpect(status().isOk());
        mockMvc.perform(platform(get(LIMITS + "/" + AGENCY)))
                .andExpect(jsonPath("$.requestsPerMinute").value(300));
        mockMvc.perform(platform(post(LIMITS + "/org/" + AGENCY + "/reset")))
                .andExpect(status().isOk());
        mockMvc.perform(platform(post(LIMITS + "/ip/10.0.0.8/reset"))).andExpect(status().isOk());

        mockMvc.perform(platform(delete(LIMITS + "/" + AGENCY))).andExpect(status().isNoContent());
        assertThat(count("SELECT COUNT(*) FROM rate_limit_tier WHERE org_id = ?", AGENCY)).isZero();
    }

    @Test
    void unknownOrInvalidRateLimitsAreRefused() throws Exception {
        send(
                        platform(put(LIMITS + "/INCONNUE")),
                        Map.of("orgId", "INCONNUE", "tierName", "x", "requestsPerMinute", 1))
                .andExpect(status().isNotFound());
        mockMvc.perform(platform(delete(LIMITS + "/INCONNUE"))).andExpect(status().isNotFound());
        send(
                        platform(post(LIMITS)),
                        Map.of("orgId", AGENCY, "tierName", "x", "requestsPerMinute", 0))
                .andExpect(status().isBadRequest());
        send(platform(post(LIMITS + "/ip/pas-une-ip/reset")), Map.of())
                .andExpect(status().isBadRequest());
    }

    // --- provisionnement -------------------------------------------------------------------

    @Test
    void anAgencyIsProvisionedOnceWithItsDefaults() throws Exception {
        String org = "ORG-PROVISION-1";
        Map<String, Object> request = new HashMap<>();
        request.put("orgId", org);
        request.put("companyName", "Agence Nouvelle");
        request.put("adminUserEmail", "admin@nouvelle.ma");
        request.put("planTier", "starter");
        request.put("includeSampleData", false);
        send(platform(post(PROVISIONING + "/initiate")), request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("pending"));
        send(platform(post(PROVISIONING + "/initiate")), request).andExpect(status().isConflict());

        mockMvc.perform(platform(post(PROVISIONING + "/" + org + "/provision")))
                .andExpect(status().isOk());
        mockMvc.perform(platform(get(PROVISIONING + "/" + org + "/status")))
                .andExpect(jsonPath("$.status").value("completed"));
        int referentials = count("SELECT COUNT(*) FROM referential WHERE org_id = ?", org);
        assertThat(referentials).isPositive();
        assertThat(count("SELECT COUNT(*) FROM white_label_config WHERE org_id = ?", org))
                .isEqualTo(1);

        mockMvc.perform(platform(post(PROVISIONING + "/" + org + "/provision")))
                .andExpect(status().isConflict());
        assertThat(count("SELECT COUNT(*) FROM referential WHERE org_id = ?", org))
                .isEqualTo(referentials);
    }

    @Test
    void incompleteOrUnknownProvisioningRequestsAreRefused() throws Exception {
        send(platform(post(PROVISIONING + "/initiate")), Map.of("companyName", "Sans id"))
                .andExpect(status().isBadRequest());
        send(
                        platform(post(PROVISIONING + "/initiate")),
                        Map.of(
                                "orgId", "ORG-PROVISION-2",
                                "companyName", "X",
                                "adminUserEmail", "a@b.ma",
                                "includeSampleData", "oui"))
                .andExpect(status().isBadRequest());
        send(
                        platform(post(PROVISIONING + "/initiate")),
                        Map.of(
                                "orgId", "ORG-PROVISION-3",
                                "companyName", "X",
                                "adminUserEmail", "a@b.ma",
                                "planTier", "illimite"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(platform(post(PROVISIONING + "/INCONNUE/provision")))
                .andExpect(status().isNotFound());
    }

    // --- droits ------------------------------------------------------------------------------

    @Test
    void anAgencyAdminReachesNoneOfThePlatformRoutes() throws Exception {
        // Corps valides : la validation passe avant le contrôle du rôle.
        Map<String, Object> config = Map.of("key", "k", "value", "v");
        Map<String, Object> tier =
                Map.of("orgId", AGENCY, "tierName", "x", "requestsPerMinute", 1000000);
        Map<String, Object> provisioning =
                Map.of("orgId", AGENCY, "companyName", "X", "adminUserEmail", "a@b.ma");
        Map<MockHttpServletRequestBuilder, Object> writes = new java.util.LinkedHashMap<>();
        writes.put(put(CONFIG + "/k"), config);
        writes.put(post(CONFIG + "/reload"), Map.of());
        writes.put(put(CONFIG + "/legacy"), config);
        writes.put(put(CONFIG + "/network"), Map.of("connectTimeout", 5000));
        writes.put(
                put(CONFIG + "/security"), Map.of("sessionTimeout", 3600, "passwordPolicy", "x"));
        writes.put(put(CONFIG + "/performance"), Map.of("batchSize", 10));
        writes.put(post(CONFIG + "/reset"), Map.of());
        writes.put(post(LIMITS), tier);
        writes.put(put(LIMITS + "/" + AGENCY), tier);
        writes.put(delete(LIMITS + "/" + AGENCY), Map.of());
        writes.put(post(LIMITS + "/org/" + AGENCY + "/reset"), Map.of());
        writes.put(post(LIMITS + "/ip/10.0.0.8/reset"), Map.of());
        writes.put(post(PROVISIONING + "/initiate"), provisioning);
        writes.put(post(PROVISIONING + "/" + AGENCY + "/provision"), Map.of());
        for (Map.Entry<MockHttpServletRequestBuilder, Object> write : writes.entrySet()) {
            send(agencyAdmin(write.getKey()), write.getValue()).andExpect(status().isForbidden());
        }
        assertThat(count("SELECT COUNT(*) FROM rate_limit_tier WHERE org_id = ?", AGENCY)).isZero();
        assertThat(count("SELECT COUNT(*) FROM tenant_provisioning WHERE org_id = ?", AGENCY))
                .isZero();
    }

    @Test
    void onlyThePlatformEmptiesTheSharedCache() throws Exception {
        mockMvc.perform(agencyAdmin(post("/api/v1/performance/cache/invalidate")))
                .andExpect(status().isForbidden());
        // Sans Redis (tests H2), la route répond 503 « cache injoignable », jamais 500.
        int status =
                mockMvc.perform(platform(post("/api/v1/performance/cache/invalidate")))
                        .andReturn()
                        .getResponse()
                        .getStatus();
        assertThat(status).isIn(200, 503);
    }
}
