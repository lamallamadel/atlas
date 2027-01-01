package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.learning.JourneyService.Step;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Rapport « Parcours » (SF-03, EX-CRM-090) : la location a ses propres étapes, candidature et
 * accord du bailleur, distinctes de l'offre et du compromis d'une vente ; l'historique d'un mandat
 * de location écrit avant son propre parcours y garde sa place.
 */
class JourneyRentMandateStepTest {

    private static final Optional<DossierWorkflow> RENT =
            DossierWorkflowCatalog.systemWorkflow(DossierWorkflowCatalog.RENT_MANDATE);
    private static final Optional<DossierWorkflow> SALE =
            DossierWorkflowCatalog.systemWorkflow("CRM_MANDATE_SALE");
    private static final Optional<DossierWorkflow> BUYER =
            DossierWorkflowCatalog.systemWorkflow("CRM_LEAD_BUY");

    private static Optional<Step> step(String code) {
        return JourneyService.step(RENT, code, DossierStatus.APPOINTMENT);
    }

    @Test
    void CA_CRM_51_la_location_a_ses_etapes_candidature_et_accord_du_bailleur() {
        assertThat(step("CRM_APPLICATION_RECEIVED")).contains(Step.APPLICATION);
        assertThat(step("CRM_APPLICATION_COMPLETE")).contains(Step.APPLICATION);
        assertThat(step("CRM_LANDLORD_APPROVED")).contains(Step.LANDLORD_APPROVAL);
        assertThat(step("CRM_LEASE_SIGNED")).contains(Step.LANDLORD_APPROVAL);
        assertThat(Step.APPLICATION.label).isEqualTo("Candidature");
        assertThat(Step.LANDLORD_APPROVAL.label).isEqualTo("Accord du bailleur");
        assertThat(Step.OFFER.label).isEqualTo("Offre");
        assertThat(Step.COMPROMISE.label).isEqualTo("Compromis");
    }

    /** Chaque parcours suit ses étapes propres, jamais celles de l'autre. */
    @Test
    void eachJourneyTracksItsOwnSteps() {
        assertThat(JourneyService.tracked(RENT))
                .contains(Step.APPLICATION, Step.LANDLORD_APPROVAL)
                .doesNotContain(Step.OFFER, Step.COMPROMISE);
        assertThat(JourneyService.tracked(SALE))
                .contains(Step.OFFER, Step.COMPROMISE)
                .doesNotContain(Step.APPLICATION, Step.LANDLORD_APPROVAL);
        assertThat(JourneyService.tracked(BUYER))
                .doesNotContain(
                        Step.OFFER, Step.COMPROMISE, Step.APPLICATION, Step.LANDLORD_APPROVAL);
        assertThat(JourneyService.tracked(Optional.empty()))
                .containsExactlyInAnyOrder(
                        Step.ARRIVED, Step.CONTACTED, Step.QUALIFIED, Step.VISIT, Step.WON);

        // Les mêmes codes, sur un mandat de vente, restent l'offre et le compromis.
        assertThat(JourneyService.step(SALE, "CRM_OFFER_RECEIVED", DossierStatus.QUALIFIED))
                .contains(Step.OFFER);
        assertThat(JourneyService.step(SALE, "CRM_COMPROMISE_SIGNED", DossierStatus.QUALIFIED))
                .contains(Step.COMPROMISE);
    }

    /**
     * Sans cela, une offre d'avant la reprise retombait sur « Visite » (statut général). Sur un
     * mandat de location, cette offre était une candidature : elle en prend la place.
     */
    @Test
    void historyWrittenBeforeTheRentJourney_keepsItsPlace() {
        assertThat(step("CRM_OFFER_RECEIVED")).contains(Step.APPLICATION);
        assertThat(step("CRM_NEGOTIATION")).contains(Step.APPLICATION);
        assertThat(step("CRM_COMPROMISE_SIGNED")).contains(Step.LANDLORD_APPROVAL);
        // Un code inconnu du type reste lu par le statut général.
        assertThat(step("B2B_DONE")).contains(Step.VISIT);
    }
}
