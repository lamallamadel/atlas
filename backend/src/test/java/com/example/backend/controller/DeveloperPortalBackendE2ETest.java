package com.example.backend.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : clés d'API de l'agence ({@code /api/v1/developer/api-keys}). Une clé
 * ouvre l'API publique sur toutes les données de l'agence : l'administrateur la crée, au niveau
 * gratuit sauf décision de la plateforme. Avant, tout membre pouvait en créer, choisir le niveau «
 * ENTERPRISE », et la route ne marchait pas avec une connexion normale (agence lue dans un attribut
 * réservé aux appels par clé).
 */
@BackendE2ETest
class DeveloperPortalBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "DEV-A";
    private static final String OTHER = "DEV-B";
    private static final String KEY = "{\"name\":\"Site vitrine\",\"tier\":\"ENTERPRISE\"}";

    @PersistenceContext private EntityManager entityManager;

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, "dev-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    @Test
    void adminCreatesAFreeKey_agentsCannot() throws Exception {
        as(post("/api/v1/developer/api-keys").content(KEY), ORG, "AGENT")
                .andExpect(status().isForbidden());
        as(post("/api/v1/developer/api-keys").content(KEY), ORG, "MANAGER")
                .andExpect(status().isForbidden());

        String created =
                as(post("/api/v1/developer/api-keys").content(KEY), ORG, "ADMIN")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.tier").value("FREE"))
                        .andExpect(jsonPath("$.plainTextKey").isNotEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();
        as(get("/api/v1/developer/api-keys/" + id), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Site vitrine"));
    }

    @Test
    void anotherAgencyNeitherSeesNorRevokesTheKey() throws Exception {
        String created =
                as(post("/api/v1/developer/api-keys").content(KEY), ORG, "ADMIN")
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();
        entityManager.flush();
        entityManager.clear();

        as(get("/api/v1/developer/api-keys/" + id), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(delete("/api/v1/developer/api-keys/" + id), OTHER, "ADMIN");
        as(get("/api/v1/developer/api-keys/" + id), ORG, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }
}
