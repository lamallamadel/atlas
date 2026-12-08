package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.service.DatabaseReplicationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lot T4 : opérations de plateforme ouvertes à tout utilisateur connecté. La mise en place de la
 * réplication insérait ses paramètres tels quels dans du SQL exécuté.
 */
@BackendE2ETest
class PlatformOperationsAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-PLATFORM-OPS";
    @Autowired private JdbcTemplate jdbc;
    @Autowired private DatabaseReplicationService replication;

    @Test
    void anAgencyMemberCannotSetUpReplication() throws Exception {
        for (String role : new String[] {"AGENT", "ADMIN"}) {
            mockMvc.perform(
                            post("/api/region/replication/setup-subscription")
                                    .param("remoteRegion", "eu-west-1")
                                    .param("connectionString", "host=attaquant.example dbname=x")
                                    .header(TENANT_HEADER, ORG)
                                    .with(asUser(ORG, "u-" + role, role)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void replicationParametersCannotCarrySql() {
        String injected = "x; CREATE TABLE pwned_t4 (id INT); --";
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> replication.createSubscriptionToRemoteRegion(injected, "host=a"))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                replication.createSubscriptionToRemoteRegion(
                                        "eu-west-1",
                                        "host=a' PUBLICATION p; DROP TABLE dossier; --"))
                .isInstanceOf(IllegalArgumentException.class);
        Integer pwned =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) ="
                                + " 'pwned_t4'",
                        Integer.class);
        assertThat(pwned).isZero();
    }

    @Test
    void latencyMetrics_onlyForConfiguredRegions() throws Exception {
        mockMvc.perform(
                        post("/api/metrics/latency")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "agent", "AGENT"))
                                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"region\":\"inventee-"
                                                + System.nanoTime()
                                                + "\",\"metric\":\"api\",\"latency\":120}"))
                .andExpect(status().isBadRequest());
    }

    /** Le contrôleur n'existe qu'avec Redis : on vérifie la règle d'accès elle-même. */
    @Test
    void wholeCacheInvalidationIsPlatformOnly() throws Exception {
        var method =
                com.example.backend.controller.PerformanceController.class.getMethod(
                        "invalidateCache");
        var rule =
                method.getAnnotation(
                        org.springframework.security.access.prepost.PreAuthorize.class);
        assertThat(rule).isNotNull();
        assertThat(rule.value()).isEqualTo("hasRole('SUPER_ADMIN')");
    }
}
