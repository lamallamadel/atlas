package com.example.backend.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.learning.JourneyService.Step;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Rapport « Parcours » (SF-03, EX-CRM-082) : les étapes de la location comptent avec celles de la
 * vente, et l'historique d'un mandat de location écrit avant son propre parcours garde sa place.
 */
class JourneyRentMandateStepTest {

    private static final Optional<DossierWorkflow> RENT =
            DossierWorkflowCatalog.systemWorkflow(DossierWorkflowCatalog.RENT_MANDATE);

    private static Optional<Step> step(String code) {
        return JourneyService.step(RENT, code, DossierStatus.APPOINTMENT);
    }

    @Test
    void applicationCountsAsOffer_landlordApprovalAndLeaseAsCompromise() {
        assertThat(step("CRM_APPLICATION_RECEIVED")).contains(Step.OFFER);
        assertThat(step("CRM_APPLICATION_COMPLETE")).contains(Step.OFFER);
        assertThat(step("CRM_LANDLORD_APPROVED")).contains(Step.COMPROMISE);
        assertThat(step("CRM_LEASE_SIGNED")).contains(Step.COMPROMISE);
        assertThat(JourneyService.tracked(RENT)).contains(Step.OFFER, Step.COMPROMISE);
        assertThat(Step.OFFER.label).isEqualTo("Offre ou candidature");
        assertThat(Step.COMPROMISE.label).isEqualTo("Compromis ou accord du bailleur");
    }

    /** Sans cela, une offre d'avant la reprise retombait sur « Visite » (statut général). */
    @Test
    void historyWrittenBeforeTheRentJourney_keepsItsPlace() {
        assertThat(step("CRM_OFFER_RECEIVED")).contains(Step.OFFER);
        assertThat(step("CRM_NEGOTIATION")).contains(Step.OFFER);
        assertThat(step("CRM_COMPROMISE_SIGNED")).contains(Step.COMPROMISE);
        // Un code inconnu du type reste lu par le statut général.
        assertThat(step("B2B_DONE")).contains(Step.VISIT);
    }
}
