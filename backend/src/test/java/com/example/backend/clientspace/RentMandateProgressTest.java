package com.example.backend.clientspace;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflow.FunnelStep;
import com.example.backend.workflow.DossierWorkflow.Stage;
import com.example.backend.workflow.DossierWorkflowCatalog;
import java.util.LinkedHashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Espace du bailleur (SF-03, EX-CRM-081) : chaque étape du parcours de location a sa phrase, sans
 * mot de la vente ; les grandes étapes parlent de candidature et de bail.
 */
class RentMandateProgressTest {

    private static final String RENT = DossierWorkflowCatalog.RENT_MANDATE;

    @Test
    void everyOpenStepOfTheRentJourney_hasItsOwnSentence_withoutSaleWords() {
        DossierWorkflow rent = DossierWorkflowCatalog.systemWorkflow(RENT).orElseThrow();
        Set<String> sentences = new LinkedHashSet<>();
        for (DossierWorkflow.State s : rent.states()) {
            if (s.stage() != Stage.OPEN) {
                continue;
            }
            String line =
                    ClientSpaceService.headline(s.code(), s.stage(), s.funnelStep(), true, true);
            assertThat(line)
                    .as(s.code())
                    .doesNotContainIgnoringCase("offre")
                    .doesNotContainIgnoringCase("compromis")
                    .doesNotContainIgnoringCase("acquéreur")
                    .doesNotContain("Étape d");
            sentences.add(line);
        }
        // Une phrase par étape : le bailleur voit son dossier avancer.
        assertThat(sentences)
                .hasSize((int) rent.states().stream().filter(s -> s.stage() == Stage.OPEN).count())
                .contains(
                        "Une candidature a été reçue",
                        "Le dossier du candidat est complet",
                        "Locataire retenu : bail en cours de signature",
                        "Le bail est signé");
    }

    @Test
    void stepper_speaksOfApplicationAndLease_forARentMandateOnly() {
        assertThat(ClientSpaceService.stepLabel(FunnelStep.OFFER, true, RENT))
                .isEqualTo("Candidature");
        assertThat(ClientSpaceService.stepLabel(FunnelStep.CLOSING, true, RENT)).isEqualTo("Bail");
        assertThat(ClientSpaceService.stepLabel(FunnelStep.OFFER, true, "CRM_MANDATE_SALE"))
                .isEqualTo("Offre");
        assertThat(ClientSpaceService.stepLabel(FunnelStep.CLOSING, true, "CRM_MANDATE_SALE"))
                .isEqualTo("Signature");
        // Une agence à son propre workflow peut ajouter une étape sans phrase : repli par étape.
        assertThat(ClientSpaceService.headline("AUTRE", Stage.OPEN, FunnelStep.OFFER, true, true))
                .isEqualTo("Étape de la candidature");
        assertThat(ClientSpaceService.headline("AUTRE", Stage.OPEN, FunnelStep.CLOSING, true, true))
                .isEqualTo("Étape du bail");
        assertThat(ClientSpaceService.headline("AUTRE", Stage.OPEN, FunnelStep.OFFER, true, false))
                .isEqualTo("Étape de l'offre");
        // Mandat de vente : phrases inchangées.
        assertThat(
                        ClientSpaceService.headline(
                                "CRM_COMPROMISE_SIGNED",
                                Stage.OPEN,
                                FunnelStep.CLOSING,
                                true,
                                false))
                .isEqualTo("Compromis signé : en route vers l'acte");
    }
}
