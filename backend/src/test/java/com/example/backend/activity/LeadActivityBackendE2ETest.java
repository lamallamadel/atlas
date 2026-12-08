package com.example.backend.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.DossierRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * Lot T4 : activités de score d'un lead ({@code /api/dossiers/{id}/activities}). La table n'a pas
 * de colonne d'agence : la lecture passait par l'identifiant du dossier seul.
 */
@BackendE2ETest
class LeadActivityBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-LEADACT-A";
    private static final String B = "ORG-LEADACT-B";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossiers;
    @Autowired private jakarta.persistence.EntityManager entityManager;

    private String url(Dossier d) {
        return "/api/dossiers/" + d.getId() + "/activities";
    }

    private org.springframework.test.web.servlet.ResultActions log(
            Dossier d, String org, String role, Map<String, Object> body) throws Exception {
        return mockMvc.perform(
                post(url(d))
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, "u-" + org, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    @Test
    void anotherAgencyNeitherReadsNorScoresTheLead() throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Lead A").persist();
        d.setScore(40);
        dossiers.saveAndFlush(d);
        log(
                        d,
                        A,
                        "AGENT",
                        Map.of(
                                "activityType",
                                "VISIT",
                                "description",
                                "Visite secrète de A",
                                "scoreImpact",
                                10))
                .andExpect(status().isCreated());
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get(url(d)).header(TENANT_HEADER, B).with(asUser(B, "u-b", "AGENT")))
                .andExpect(status().isNotFound());
        log(d, B, "AGENT", Map.of("activityType", "SPAM", "scoreImpact", -50))
                .andExpect(status().isNotFound());
        assertThat(dossiers.findById(d.getId()).orElseThrow().getScore()).isEqualTo(50);
    }

    @Test
    void scoreStaysBetween0And100_andTheImpactIsBounded() throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(A).withLeadName("Lead A").persist();
        d.setScore(95);
        dossiers.saveAndFlush(d);

        log(d, A, "AGENT", Map.of("activityType", "OFFER", "scoreImpact", 1000))
                .andExpect(status().isBadRequest());
        log(d, A, "AGENT", Map.of("activityType", "OFFER", "scoreImpact", 20))
                .andExpect(status().isCreated());
        assertThat(dossiers.findById(d.getId()).orElseThrow().getScore()).isEqualTo(100);
        log(d, A, "AGENT", Map.of("activityType", "NO_SHOW", "scoreImpact", -100))
                .andExpect(status().isCreated());
        assertThat(dossiers.findById(d.getId()).orElseThrow().getScore()).isZero();
        mockMvc.perform(get(url(d)).header(TENANT_HEADER, A).with(asUser(A, "u-a", "AGENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        // Données manquantes.
        log(d, A, "AGENT", Map.of("scoreImpact", 5)).andExpect(status().isBadRequest());
    }
}
