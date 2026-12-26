package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.DossierStatusHistory;
import com.example.backend.entity.LeadScoringConfig;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.DossierStatusHistoryRepository;
import com.example.backend.repository.LeadScoreRepository;
import com.example.backend.repository.LeadScoringConfigRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Score des leads : calculé pour tous, sans changer un statut que l'agence n'a pas confié. */
@BackendE2ETest
class AutoQualificationBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "SCORE-AUTO";
    private static final String DEFS = "/api/v1/workflow/definitions";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AutoQualificationService service;
    @Autowired private LeadScoringConfigRepository configs;
    @Autowired private LeadScoreRepository scores;
    @Autowired private DossierRepository dossiers;
    @Autowired private DossierStatusHistoryRepository history;
    @Autowired private EntityManager entityManager;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    /** Seuil à 0 : tout dossier l'atteint. */
    private void config(Boolean auto) {
        LeadScoringConfig c = new LeadScoringConfig();
        c.setOrgId(ORG);
        c.setConfigName("Barème");
        c.setAutoQualificationThreshold(0);
        if (auto != null) {
            c.setAutoQualificationEnabled(auto);
        }
        configs.save(c);
    }

    private Dossier lead(DossierStatus status) {
        return data.dossierBuilder()
                .withOrgId(ORG)
                .withLeadName("Yasmine")
                .withCaseType("CRM_LEAD_BUY")
                .withStatus(status)
                .persist();
    }

    private void run() {
        entityManager.flush();
        entityManager.clear();
        TenantContext.clear();
        service.autoQualifyLeads();
        entityManager.flush();
        entityManager.clear();
    }

    private Dossier reread(Dossier d) {
        return dossiers.findById(d.getId()).orElseThrow();
    }

    private List<DossierStatusHistory> moves(Dossier d) {
        return history.findAll().stream()
                .filter(h -> d.getId().equals(h.getDossierId()))
                .filter(h -> h.getToStatus() == DossierStatus.QUALIFYING)
                .toList();
    }

    @Test
    void byDefaultTheScoreIsComputedAndTheStatusStays() {
        config(null);
        Dossier d = lead(DossierStatus.NEW);

        run();

        assertThat(scores.findByDossierId(d.getId())).isPresent();
        assertThat(reread(d).getStatus()).isEqualTo(DossierStatus.NEW);
        assertThat(moves(d)).isEmpty();
    }

    @Test
    void switchedOn_theLeadMovesOnce_withItsReason() {
        config(true);
        Dossier d = lead(DossierStatus.NEW);

        run();
        run();

        assertThat(reread(d).getStatusCode()).isEqualTo("CRM_QUALIFYING");
        assertThat(moves(d))
                .singleElement()
                .satisfies(
                        h -> {
                            assertThat(h.getFromCode()).isEqualTo("CRM_NEW");
                            assertThat(h.getToCode()).isEqualTo("CRM_QUALIFYING");
                            assertThat(h.getReason()).startsWith("Qualification automatique");
                        });
    }

    /** Un passage soumis à la validation d'un manager n'est jamais fait par le système. */
    @Test
    @SuppressWarnings("unchecked")
    void aMoveThatNeedsAManagerIsLeftAlone() throws Exception {
        Map<String, Object> def =
                objectMapper.convertValue(
                        json(admin(post(DEFS + "/from-system/CRM_LEAD_BUY"))), Map.class);
        long id = ((Number) def.get("id")).longValue();
        int marked = 0;
        for (Map<String, Object> t : (List<Map<String, Object>>) def.get("transitionsJson")) {
            if ("CRM_NEW".equals(t.get("fromState")) && "CRM_QUALIFYING".equals(t.get("toState"))) {
                t.put("requiresApproval", true);
                marked++;
            }
        }
        assertThat(marked).isEqualTo(1);
        json(admin(put(DEFS + "/" + id).content(objectMapper.writeValueAsString(def))));
        json(admin(post(DEFS + "/" + id + "/publish")));
        json(admin(post(DEFS + "/" + id + "/activate")));
        config(true);
        Dossier d = lead(DossierStatus.NEW);

        run();

        assertThat(scores.findByDossierId(d.getId())).isPresent();
        assertThat(reread(d).getStatusCode()).isEqualTo("CRM_NEW");
        assertThat(moves(d)).isEmpty();
    }

    /** Seuls les 100 premiers étaient lus : les suivants pouvaient n'être jamais notés. */
    @Test
    void everyNewLeadIsScored_beyondTheFirstHundred() {
        config(null);
        List<Dossier> all = new ArrayList<>();
        for (int i = 0; i < 105; i++) {
            all.add(lead(DossierStatus.NEW));
        }

        run();

        assertThat(scores.findByDossierIdIn(all.stream().map(Dossier::getId).toList()))
                .hasSize(105);
    }

    @Test
    void theAdminSwitchesItOn_andOnlyOneConfigurationIsActive() throws Exception {
        mockMvc.perform(admin(get("/api/lead-scoring/config/active")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.autoQualificationEnabled").value(false))
                .andExpect(jsonPath("$.autoQualificationThreshold").value(70))
                .andExpect(jsonPath("$.sourceWeights.referral").value(25));
        assertThat(configs.findByOrgIdAndIsActiveTrue(ORG)).isEmpty();

        String on = "{\"configName\":\"Barème\",\"autoQualificationEnabled\":true}";
        json(admin(post("/api/lead-scoring/config").content(on)), 201);
        long second = json(admin(post("/api/lead-scoring/config").content(on)), 201).get("id").asLong();
        entityManager.flush();
        entityManager.clear();

        assertThat(configs.findByOrgIdAndIsActiveTrue(ORG))
                .singleElement()
                .satisfies(
                        c -> {
                            assertThat(c.getId()).isEqualTo(second);
                            assertThat(c.getAutoQualificationEnabled()).isTrue();
                        });
        mockMvc.perform(
                        admin(
                                put("/api/lead-scoring/config/" + second)
                                        .content("{\"sourceWeights\":{\"web\":500}}")))
                .andExpect(status().isBadRequest());
    }

    /** Un dossier clos garde son score, mais n'est plus une priorité. */
    @Test
    void closedLeadsLeaveThePriorityList() throws Exception {
        config(null);
        Dossier open = lead(DossierStatus.NEW);
        Dossier later = lead(DossierStatus.NEW);
        run();
        entityManager
                .createNativeQuery(
                        "UPDATE dossier SET status = 'LOST', status_code = 'CRM_CLOSED_LOST',"
                                + " loss_reason = 'OTHER' WHERE id = ?")
                .setParameter(1, later.getId())
                .executeUpdate();
        entityManager.clear();

        JsonNode list = json(admin(get("/api/lead-scoring/priority-queue")));

        assertThat(list).hasSize(1);
        assertThat(list.get(0).at("/dossier/id").asLong()).isEqualTo(open.getId());
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder b) {
        return b.header("X-Org-Id", ORG)
                .with(asUser(ORG, "admin-score", "ADMIN"))
                .contentType(MediaType.APPLICATION_JSON);
    }

    private JsonNode json(MockHttpServletRequestBuilder b) throws Exception {
        String body =
                mockMvc.perform(b)
                        .andExpect(status().is2xxSuccessful())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return body.isEmpty() ? objectMapper.createObjectNode() : objectMapper.readTree(body);
    }

    private JsonNode json(MockHttpServletRequestBuilder b, int expected) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(b)
                        .andExpect(status().is(expected))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }
}
