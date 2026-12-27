package com.example.backend.controller;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.learning.DossierOutcomeService;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Page « Rapports » : chaque chiffre vient des dossiers de l'agence, aucun n'est inventé. */
@BackendE2ETest
class ReportingFiguresBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "reports-chiffres";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private DossierOutcomeService outcomes;

    @BeforeEach
    void tenant() {
        TenantContext.setOrgId(ORG);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private ResultActions report(String name) throws Exception {
        return mockMvc.perform(
                        get("/api/v1/reports/" + name)
                                .header("X-Org-Id", ORG)
                                .with(jwtAs(ORG, "u-manager", "MANAGER")))
                .andExpect(status().isOk());
    }

    private Dossier dossier(DossierStatus status, String agentId, String agentName) {
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Client " + status)
                        .withStatus(status)
                        .persist();
        d.setAssignedTo(agentId);
        d.setAssignedToName(agentName);
        return dossiers.saveAndFlush(d);
    }

    @Test
    void aucunePrevisionInventee() throws Exception {
        report("analytics").andExpect(jsonPath("$.revenueForecast").doesNotExist());
    }

    @Test
    void sansDonnee_unIndicateurEstAbsent_pasAZero() throws Exception {
        dossier(DossierStatus.NEW, null, null);
        report("kpi")
                .andExpect(jsonPath("$.averageResponseTimeHours").value(nullValue()))
                .andExpect(jsonPath("$.appointmentShowRate").value(nullValue()))
                .andExpect(jsonPath("$.pipelineVelocityDays").value(nullValue()));
    }

    @Test
    void lesDossiersSontComptesParAgentEnCharge() throws Exception {
        dossier(DossierStatus.WON, "a-1", "Nadia Idrissi");
        dossier(DossierStatus.NEW, "a-1", "Nadia Idrissi");
        dossier(DossierStatus.NEW, null, null);
        report("analytics")
                .andExpect(jsonPath("$.agentPerformance.length()").value(2))
                .andExpect(jsonPath("$.agentPerformance[0].agentName").value("Nadia Idrissi"))
                .andExpect(jsonPath("$.agentPerformance[0].dossiersAssigned").value(2))
                .andExpect(jsonPath("$.agentPerformance[0].dossiersWon").value(1))
                // Dossiers sans agent : une ligne à part, pour que le total soit juste.
                .andExpect(jsonPath("$.agentPerformance[1].agentId").value(nullValue()))
                .andExpect(jsonPath("$.agentPerformance[1].dossiersAssigned").value(1));
    }

    @Test
    void lesEtapesComptentTousLesDossiers_perdusCompris() throws Exception {
        dossier(DossierStatus.NEW, null, null);
        dossier(DossierStatus.NEW, null, null);
        dossier(DossierStatus.WON, null, null);
        dossier(DossierStatus.LOST, null, null);
        report("analytics")
                .andExpect(jsonPath("$.conversionFunnel.length()").value(6))
                .andExpect(jsonPath("$.conversionFunnel[0].stage").value("NEW"))
                .andExpect(jsonPath("$.conversionFunnel[0].count").value(2))
                .andExpect(jsonPath("$.conversionFunnel[0].percentage").value(50.0))
                .andExpect(jsonPath("$.conversionFunnel[5].stage").value("LOST"))
                .andExpect(jsonPath("$.conversionFunnel[5].count").value(1))
                .andExpect(jsonPath("$.leadSources[0].won").value(1));
    }

    @Test
    void leDelaiDUnGainVaDeLArriveeALaCloture() throws Exception {
        Dossier d = dossier(DossierStatus.WON, "a-1", "Nadia Idrissi");
        outcomes.record(d, d.getCreatedAt().plusDays(10));
        // Une modification après la clôture ne rallonge pas le délai.
        d.setNotes("Remise des clés faite");
        dossiers.saveAndFlush(d);
        report("kpi").andExpect(jsonPath("$.pipelineVelocityDays").value(10.0));
    }

    @Test
    void laPremiereReponseEstLePremierMessageEnvoye() throws Exception {
        Dossier d = dossier(DossierStatus.QUALIFYING, "a-1", "Nadia Idrissi");
        for (int hours : new int[] {6, 2}) {
            data.messageBuilder()
                    .withOrgId(ORG)
                    .withDossier(d)
                    .withDirection(MessageDirection.OUTBOUND)
                    .withTimestamp(d.getCreatedAt().plusHours(hours))
                    .persist();
        }
        report("kpi").andExpect(jsonPath("$.averageResponseTimeHours", closeTo(2.0, 0.05)));
    }

    /** « Website » et « Site web » sont une seule origine, et le lien du rapport les ouvre toutes. */
    @Test
    void uneOrigineEcriteDeDeuxFaconsNeCompteQuUneFois() throws Exception {
        for (String source : new String[] {"Website", "Site web", "Walk-in", "Mubawab"}) {
            Dossier d = dossier(DossierStatus.NEW, null, null);
            d.setLeadSource(source);
            dossiers.saveAndFlush(d);
        }
        report("analytics")
                .andExpect(jsonPath("$.leadSources.length()").value(3))
                .andExpect(jsonPath("$.leadSources[0].source").value("Site web"))
                .andExpect(jsonPath("$.leadSources[0].count").value(2));
        for (String[] expected : new String[][] {{"Site web", "2"}, {"Visite en agence", "1"}}) {
            mockMvc.perform(
                            get("/api/v1/dossiers")
                                    .param("leadSource", expected[0])
                                    .header("X-Org-Id", ORG)
                                    .with(jwtAs(ORG, "u-manager", "MANAGER", "PRO")))
                    .andExpect(status().isOk())
                    .andExpect(
                            jsonPath("$.totalElements").value(Integer.parseInt(expected[1])));
        }
    }
}
