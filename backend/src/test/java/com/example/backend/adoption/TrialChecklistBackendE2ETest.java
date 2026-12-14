package com.example.backend.adoption;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Vague 3 du plan « 5 CRM », action 13 : liste de démarrage de l'essai ({@code GET
 * /api/v1/onboarding/checklist}). Lecture seule : pas de 400, pas de doublon, pas de module ; une
 * agence en lecture seule peut toujours la lire (pas de 402). Chaque étape est lue dans les données
 * de l'agence qui appelle, jamais dans celles d'une autre.
 */
@BackendE2ETest
class TrialChecklistBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-CHECK-A";
    private static final String B = "ORG-CHECK-B";

    @Autowired private AgencyStates agencies;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TrialChecklistService service;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private AgencySubscriptionRepository subscriptions;

    private ResultActions checklist(String org, String role) throws Exception {
        return mockMvc.perform(
                get("/api/v1/onboarding/checklist")
                        .header(TENANT_HEADER, org)
                        .with(asUser(org, role.toLowerCase() + "-" + org, role)));
    }

    private void dossier(String org) {
        testDataBuilder.dossierBuilder().withOrgId(org).persist();
    }

    private void publishedListing(String org) {
        testDataBuilder
                .annonceBuilder()
                .withOrgId(org)
                .withStatus(AnnonceStatus.PUBLISHED)
                .persist();
    }

    @Test
    void newTrialAgency_seesFourOpenSteps_andTrialEnd() throws Exception {
        agencies.active(A);
        checklist(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionState").value("TRIAL"))
                .andExpect(jsonPath("$.trialEndsAt").isNotEmpty())
                .andExpect(jsonPath("$.totalCount").value(4))
                .andExpect(jsonPath("$.doneCount").value(0))
                .andExpect(jsonPath("$.steps[0].key").value("leads"))
                .andExpect(jsonPath("$.steps[1].key").value("whatsapp"))
                .andExpect(jsonPath("$.steps[2].key").value("team"))
                .andExpect(jsonPath("$.steps[3].key").value("listings"));
    }

    @Test
    void steps_followTheAgencyData_andNeverAnotherAgency() throws Exception {
        agencies.active(A);
        agencies.active(B);
        dossier(B);
        publishedListing(B);
        service.recordInvite(B, "admin-" + B);

        // Les données de B ne cochent rien chez A.
        checklist(A, "ADMIN").andExpect(jsonPath("$.doneCount").value(0));

        checklist(B, "MANAGER")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[0].done").value(true))
                .andExpect(jsonPath("$.steps[1].done").value(false))
                .andExpect(jsonPath("$.steps[2].done").value(true))
                .andExpect(jsonPath("$.steps[3].done").value(true))
                .andExpect(jsonPath("$.doneCount").value(3));
    }

    @Test
    void recordInvite_twice_keepsOneRow() throws Exception {
        agencies.active(A);
        service.recordInvite(A, "admin-" + A);
        service.recordInvite(A, "admin-" + A);
        Integer rows =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM tenant_onboarding WHERE org_id = ? AND user_id = ?",
                        Integer.class,
                        A,
                        "admin-" + A);
        org.assertj.core.api.Assertions.assertThat(rows).isEqualTo(1);
        checklist(A, "PRO").andExpect(jsonPath("$.steps[2].done").value(true));
    }

    @Test
    void paidAgency_hasNoTrialEnd() throws Exception {
        agencies.active(A);
        AgencySubscriptionEntity sub = subscriptions.findByOrgId(A).orElseThrow();
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setPaidUntil(LocalDateTime.now().plusDays(20));
        subscriptions.saveAndFlush(sub);
        checklist(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionState").value("ACTIVE"))
                .andExpect(jsonPath("$.trialEndsAt").doesNotExist());
    }

    @Test
    void readOnlyAgency_canStillReadIt() throws Exception {
        agencies.readOnly(A);
        checklist(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subscriptionState").value("READ_ONLY"));
    }

    @Test
    void roleOutsideTheAgencyTeam_isRefused() throws Exception {
        agencies.active(A);
        checklist(A, "CLIENT").andExpect(status().isForbidden());
    }
}
