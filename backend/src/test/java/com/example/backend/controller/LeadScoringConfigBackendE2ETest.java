package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.LeadScoreRepository;
import com.example.backend.repository.LeadScoringConfigRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : configuration et calcul du score des leads ({@code /api/lead-scoring}).
 * Cas : rôle autorisé et relecture, données invalides, rôle refusé, autre agence, lecture seule.
 * Pas de module dédié (pas de cas 403 FEATURE_DISABLED) ; pas de portée « mes dossiers » propre (le
 * calcul charge le dossier par identifiant, couvert par le filtre).
 */
@BackendE2ETest
class LeadScoringConfigBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "SCORE-A";
    private static final String OTHER = "SCORE-B";
    private static final String CONFIG =
            "{\"configName\":\"Standard\",\"isActive\":true,\"autoQualificationThreshold\":70}";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private LeadScoringConfigRepository configs;
    @Autowired private LeadScoreRepository scores;
    @Autowired private AgencyStates agencies;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    /**
     * Chaque requête réelle a sa propre session : on vide celle du test pour qu'un objet préparé ne
     * soit pas relu depuis le cache de session (qui ignore le filtre d'agence).
     */
    private void newSession() {
        entityManager.flush();
        entityManager.clear();
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, "score-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private long createConfig(String org) throws Exception {
        String body =
                as(post("/api/lead-scoring/config").content(CONFIG), org, "ADMIN")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    @Test
    void adminConfiguresTheScore_andReadsItBack() throws Exception {
        long id = createConfig(ORG);
        as(get("/api/lead-scoring/config/" + id), ORG, "AGENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configName").value("Standard"))
                .andExpect(jsonPath("$.autoQualificationThreshold").value(70));

        as(
                        put("/api/lead-scoring/config/" + id)
                                .content("{\"autoQualificationThreshold\":55}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isOk());
        assertThat(configs.findById(id).orElseThrow().getAutoQualificationThreshold())
                .isEqualTo(55);
        assertThat(configs.findById(id).orElseThrow().getConfigName())
                .as("champ absent inchangé")
                .isEqualTo("Standard");

        as(delete("/api/lead-scoring/config/" + id), ORG, "ADMIN")
                .andExpect(status().isNoContent());
        assertThat(configs.findById(id)).isEmpty();
    }

    @Test
    void invalidConfigIsRefused_andNothingIsSaved() throws Exception {
        long before = configs.count();
        as(post("/api/lead-scoring/config").content("{\"isActive\":true}"), ORG, "ADMIN")
                .andExpect(status().isBadRequest());
        as(post("/api/lead-scoring/config").content("{\"configName\":\"  \"}"), ORG, "ADMIN")
                .andExpect(status().isBadRequest());
        as(
                        post("/api/lead-scoring/config")
                                .content(
                                        "{\"configName\":\"X\",\"autoQualificationThreshold\":140}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isBadRequest());
        assertThat(configs.count()).isEqualTo(before);
    }

    @Test
    void onlyTheAdminChangesTheConfiguration() throws Exception {
        long id = createConfig(ORG);
        for (String role : new String[] {"AGENT", "MANAGER"}) {
            as(post("/api/lead-scoring/config").content(CONFIG), ORG, role)
                    .andExpect(status().isForbidden());
            as(
                            put("/api/lead-scoring/config/" + id)
                                    .content("{\"autoQualificationThreshold\":1}"),
                            ORG,
                            role)
                    .andExpect(status().isForbidden());
            as(delete("/api/lead-scoring/config/" + id), ORG, role)
                    .andExpect(status().isForbidden());
            as(post("/api/lead-scoring/recalculate-all"), ORG, role)
                    .andExpect(status().isForbidden());
        }
        assertThat(configs.findById(id).orElseThrow().getAutoQualificationThreshold())
                .isEqualTo(70);
    }

    @Test
    void anotherAgencyNeitherSeesNorChangesTheConfiguration() throws Exception {
        long id = createConfig(ORG);
        newSession();
        as(get("/api/lead-scoring/config/" + id), OTHER, "ADMIN").andExpect(status().isNotFound());
        as(
                        put("/api/lead-scoring/config/" + id)
                                .content("{\"autoQualificationThreshold\":1}"),
                        OTHER,
                        "ADMIN")
                .andExpect(status().isNotFound());
        as(delete("/api/lead-scoring/config/" + id), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(get("/api/lead-scoring/config"), OTHER, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(configs.findById(id).orElseThrow().getAutoQualificationThreshold())
                .isEqualTo(70);
    }

    @Test
    void agentScoresADossierOfTheirAgency_notAnother() throws Exception {
        Dossier mine = data.dossierBuilder().withOrgId(ORG).withLeadName("Score A").persist();
        Dossier theirs = data.dossierBuilder().withOrgId(OTHER).withLeadName("Score B").persist();
        newSession();

        as(post("/api/lead-scoring/calculate/" + mine.getId()), ORG, "AGENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossierId").value(mine.getId()))
                .andExpect(jsonPath("$.totalScore").isNumber());
        assertThat(scores.findByDossierId(mine.getId())).isPresent();

        as(post("/api/lead-scoring/calculate/" + theirs.getId()), ORG, "AGENT")
                .andExpect(status().isNotFound());
        assertThat(scores.findByDossierId(theirs.getId())).isEmpty();
    }

    @Test
    void readOnlyAgencyCannotChangeAnything() throws Exception {
        long id = createConfig(ORG);
        agencies.readOnly(ORG);
        as(
                        put("/api/lead-scoring/config/" + id)
                                .content("{\"autoQualificationThreshold\":1}"),
                        ORG,
                        "ADMIN")
                .andExpect(status().isPaymentRequired());
        as(get("/api/lead-scoring/config/" + id), ORG, "ADMIN").andExpect(status().isOk());
    }
}
