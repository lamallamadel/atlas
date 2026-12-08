package com.example.backend.platform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.ApiUsageEntity;
import com.example.backend.repository.ApiKeyRepository;
import com.example.backend.repository.ApiUsageRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Lot T4 (balayage des tables sans filtre d'agence) : la consommation d'une clé d'API n'est lue que
 * par l'agence qui possède la clé. {@code api_usage} n'a pas de filtre d'agence ; la route lisait
 * la clé par son seul id.
 */
@BackendE2ETest
class ApiKeyUsageAccessBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG_A = "USAGE-A";
    private static final String ORG_B = "USAGE-B";

    @Autowired private ApiKeyRepository keys;
    @Autowired private ApiUsageRepository usages;
    @PersistenceContext private EntityManager entityManager;

    private Long seedKeyOfAgencyA() {
        ApiKeyEntity key = new ApiKeyEntity();
        key.setOrgId(ORG_A);
        key.setName("Clé de A");
        key.setKeyHash("hash-usage-a");
        key.setKeyPrefix("ak_usage");
        key = keys.save(key);

        ApiUsageEntity usage = new ApiUsageEntity();
        usage.setOrgId(ORG_A);
        usage.setApiKeyId(key.getId());
        usage.setUsageDate(LocalDate.now());
        usage.setEndpoint("/api/public/v1/annonces-de-A");
        usage.setRequestCount(7L);
        usage.setSuccessCount(7L);
        usage.setErrorCount(0L);
        usage.setAvgResponseTimeMs(12.0);
        usages.save(usage);
        entityManager.flush();
        entityManager.clear();
        return key.getId();
    }

    @Test
    void anotherAgencyDoesNotReadTheUsageOfAKey() throws Exception {
        Long id = seedKeyOfAgencyA();

        mockMvc.perform(
                        get("/api/v1/developer/api-keys/" + id + "/usage")
                                .header("X-Org-Id", ORG_B)
                                .with(asUser(ORG_B, "usage-b", "ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void theAgencyReadsTheUsageOfItsKey() throws Exception {
        Long id = seedKeyOfAgencyA();

        mockMvc.perform(
                        get("/api/v1/developer/api-keys/" + id + "/usage")
                                .header("X-Org-Id", ORG_A)
                                .with(asUser(ORG_A, "usage-a", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].endpoint").value("/api/public/v1/annonces-de-A"))
                .andExpect(jsonPath("$[0].requestCount").value(7));
    }
}
