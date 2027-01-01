package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.WorkflowDefinition;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.service.DossierStatusTransitionService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DossierWorkflowCatalogTest {

    /** Le modèle système doit autoriser exactement les transitions de l'ancien enum (phase A). */
    @Test
    void systemLeadWorkflowMatchesLegacyEnumMatrix() {
        DossierStatusTransitionService legacy =
                new DossierStatusTransitionService(null, null, null, null);
        DossierWorkflow workflow = DossierWorkflowCatalog.systemWorkflow("CRM_LEAD").orElseThrow();

        for (DossierStatus from : DossierStatus.values()) {
            for (DossierStatus to : DossierStatus.values()) {
                boolean legacyAllowed = legacy.isTransitionAllowed(from, to);
                boolean workflowAllowed =
                        workflow.transition(
                                        DossierStatusCodes.toCode(from),
                                        DossierStatusCodes.toCode(to))
                                .isPresent();
                assertThat(workflowAllowed).as("%s -> %s", from, to).isEqualTo(legacyAllowed);
            }
        }
    }

    @Test
    void everyEnumStatusHasAStateWithConsistentStage() {
        DossierWorkflow workflow = DossierWorkflowCatalog.systemWorkflow("CRM_LEAD").orElseThrow();
        for (DossierStatus s : DossierStatus.values()) {
            DossierWorkflow.State state =
                    workflow.state(DossierStatusCodes.toCode(s)).orElseThrow();
            DossierWorkflow.Stage expected =
                    switch (s) {
                        case WON -> DossierWorkflow.Stage.WON;
                        case LOST -> DossierWorkflow.Stage.LOST;
                        default -> DossierWorkflow.Stage.OPEN;
                    };
            assertThat(state.stage()).as(s.name()).isEqualTo(expected);
        }
        assertThat(workflow.initialState()).isEqualTo(DossierStatusCodes.CRM_NEW);
    }

    @Test
    void systemWorkflowsCoverLeadCaseTypesOnly() {
        assertThat(DossierWorkflowCatalog.systemWorkflow("CRM_LEAD")).isPresent();
        assertThat(DossierWorkflowCatalog.systemWorkflow("CRM_LEAD_BUY")).isPresent();
        assertThat(DossierWorkflowCatalog.systemWorkflow("CRM_LEAD_RENT")).isPresent();
        assertThat(DossierWorkflowCatalog.systemWorkflow("CRM_LEAD_B2B_DEMO")).isPresent();
        assertThat(DossierWorkflowCatalog.systemWorkflow("CRM_SALE_TRANSACTION")).isEmpty();
        assertThat(DossierWorkflowCatalog.systemWorkflow(null)).isEmpty();
    }

    @Test
    void normalizeMapsLegacyNamesAndKeepsCodes() {
        assertThat(DossierStatusCodes.normalize("APPOINTMENT")).isEqualTo("CRM_VISIT_PLANNED");
        assertThat(DossierStatusCodes.normalize("CRM_NEGOTIATION")).isEqualTo("CRM_NEGOTIATION");
        assertThat(DossierStatusCodes.effectiveCaseType(" ")).isEqualTo("CRM_LEAD");
    }

    @Test
    void orgDefinitionIsParsedFromEditorJson() {
        WorkflowDefinition def = new WorkflowDefinition();
        def.setCaseType("CRM_LEAD_RENT");
        def.setStatesJson(
                List.of(
                        Map.of("stateCode", "CRM_NEW", "isInitial", true, "isFinal", false),
                        Map.of("stateCode", "CRM_QUALIFIED", "isFinal", false),
                        Map.of("stateCode", "CRM_CLOSED_LOST", "isFinal", true)));
        def.setTransitionsJson(
                List.of(
                        Map.of(
                                "fromState",
                                "CRM_NEW",
                                "toState",
                                "CRM_QUALIFIED",
                                "requiredFields",
                                List.of("leadPhone"),
                                "allowedRoles",
                                List.of("MANAGER")),
                        Map.of(
                                "fromState",
                                "CRM_NEW",
                                "toState",
                                "CRM_CLOSED_LOST",
                                "isActive",
                                false)));

        DossierWorkflow w = DossierWorkflow.fromDefinition(def);

        assertThat(w.source()).isEqualTo(DossierWorkflow.SOURCE_ORG);
        assertThat(w.initialState()).isEqualTo("CRM_NEW");
        assertThat(w.stateCodes()).containsExactly("CRM_NEW", "CRM_QUALIFIED", "CRM_CLOSED_LOST");
        assertThat(w.state("CRM_CLOSED_LOST").orElseThrow().stage())
                .isEqualTo(DossierWorkflow.Stage.LOST);
        assertThat(w.targetsFrom("CRM_NEW")).containsExactly("CRM_QUALIFIED");
        DossierWorkflow.Transition t = w.transition("CRM_NEW", "CRM_QUALIFIED").orElseThrow();
        assertThat(t.requiredFields()).containsExactly("leadPhone");
        assertThat(t.allowedRoles()).containsExactly("MANAGER");
    }

    // ------------------------------------------------------------------------------------
    // Mandat de location : son propre parcours après les visites (SF-03, décision D17)
    // ------------------------------------------------------------------------------------

    private static final String RENT = DossierWorkflowCatalog.RENT_MANDATE;
    private static final List<String> RETIRED =
            List.of(
                    DossierWorkflowCatalog.OFFER_RECEIVED,
                    DossierWorkflowCatalog.NEGOTIATION,
                    DossierWorkflowCatalog.COMPROMISE_SIGNED);

    @Test
    void rentMandate_leavesTheSaleJourneyAfterTheVisits() {
        DossierWorkflow rent = DossierWorkflowCatalog.systemWorkflow(RENT).orElseThrow();
        DossierWorkflow sale =
                DossierWorkflowCatalog.systemWorkflow("CRM_MANDATE_SALE").orElseThrow();

        assertThat(rent.stateCodes())
                .containsExactly(
                        "CRM_MANDATE_PENDING",
                        "CRM_MANDATE_SIGNED",
                        "CRM_LISTED",
                        "CRM_VISIT_PLANNED",
                        "CRM_VISIT_DONE",
                        "CRM_APPLICATION_RECEIVED",
                        "CRM_APPLICATION_COMPLETE",
                        "CRM_LANDLORD_APPROVED",
                        "CRM_LEASE_SIGNED",
                        "CRM_CLOSED_WON",
                        "CRM_CLOSED_LOST");
        assertThat(rent.stateCodes()).doesNotContainAnyElementsOf(RETIRED);
        // Le mandat de vente ne bouge pas.
        assertThat(sale.stateCodes())
                .containsAll(RETIRED)
                .doesNotContain(
                        "CRM_APPLICATION_RECEIVED",
                        "CRM_APPLICATION_COMPLETE",
                        "CRM_LANDLORD_APPROVED",
                        "CRM_LEASE_SIGNED");
        // Jusqu'aux visites, les deux mandats se suivent : mêmes étapes, mêmes exigences.
        for (String code :
                List.of(
                        "CRM_MANDATE_PENDING",
                        "CRM_MANDATE_SIGNED",
                        "CRM_LISTED",
                        "CRM_VISIT_PLANNED",
                        "CRM_VISIT_DONE")) {
            assertThat(rent.state(code)).as(code).isEqualTo(sale.state(code));
        }
    }

    /** Aucune étape ouverte n'est une impasse : chacune mène à « Gagné » et à « Perdu ». */
    @Test
    void rentMandate_everyOpenStepReachesBothOutcomes() {
        DossierWorkflow rent = DossierWorkflowCatalog.systemWorkflow(RENT).orElseThrow();
        for (DossierWorkflow.State state : rent.states()) {
            if (state.stage() != DossierWorkflow.Stage.OPEN) {
                assertThat(rent.targetsFrom(state.code())).as(state.code()).isEmpty();
                continue;
            }
            assertThat(reachable(rent, state.code()))
                    .as(state.code())
                    .contains("CRM_CLOSED_WON", "CRM_CLOSED_LOST");
            assertThat(rent.targetsFrom(state.code())).as(state.code()).contains("CRM_CLOSED_LOST");
        }
        // L'accord du bailleur se donne sur un dossier complet, le bail se signe après l'accord.
        assertThat(rent.targetsFrom("CRM_APPLICATION_RECEIVED"))
                .doesNotContain("CRM_LANDLORD_APPROVED", "CRM_LEASE_SIGNED");
        assertThat(rent.targetsFrom("CRM_APPLICATION_COMPLETE")).doesNotContain("CRM_LEASE_SIGNED");
        assertThat(rent.targetsFrom("CRM_LANDLORD_APPROVED")).doesNotContain("CRM_CLOSED_WON");
    }

    private static java.util.Set<String> reachable(DossierWorkflow w, String from) {
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        java.util.Deque<String> todo = new java.util.ArrayDeque<>(List.of(from));
        while (!todo.isEmpty()) {
            for (String next : w.targetsFrom(todo.pop())) {
                if (seen.add(next)) {
                    todo.push(next);
                }
            }
        }
        return seen;
    }

    /**
     * Une étape retirée garde sa place dans l'entonnoir et donne une étape du nouveau parcours au
     * même statut général : la reprise ne touche pas la colonne {@code status}.
     */
    @Test
    void rentMandate_retiredStepsAreKnown_andTheirSuccessorKeepsTheGeneralStatus() {
        DossierWorkflow rent = DossierWorkflowCatalog.systemWorkflow(RENT).orElseThrow();
        for (String code : RETIRED) {
            DossierWorkflow.State old =
                    DossierWorkflowCatalog.retiredState(RENT, code).orElseThrow();
            String next = DossierWorkflowCatalog.successor(RENT, code).orElseThrow();
            DossierWorkflow.State now = rent.state(next).orElseThrow();

            assertThat(DossierWorkflowCatalog.knows(RENT, code)).as(code).isTrue();
            assertThat(now.stage()).as(code).isEqualTo(DossierWorkflow.Stage.OPEN);
            assertThat(now.funnelStep()).as(code).isEqualTo(old.funnelStep());
            assertThat(DossierStatusCodes.project(next, now))
                    .as(code)
                    .isEqualTo(DossierStatusCodes.project(code, old));
            // Rien de retiré pour le mandat de vente, qui porte toujours ces étapes.
            assertThat(DossierWorkflowCatalog.retiredState("CRM_MANDATE_SALE", code)).isEmpty();
            assertThat(DossierWorkflowCatalog.successor("CRM_MANDATE_SALE", code)).isEmpty();
        }
        // La reprise n'affirme ni dossier complet ni bail signé.
        assertThat(
                        RETIRED.stream()
                                .map(c -> DossierWorkflowCatalog.successor(RENT, c).orElseThrow()))
                .doesNotContain("CRM_APPLICATION_COMPLETE", "CRM_LEASE_SIGNED");
        assertThat(DossierWorkflowCatalog.successor(RENT, "CRM_LISTED")).isEmpty();
        assertThat(DossierWorkflowCatalog.knows(RENT, "B2B_NEW")).isFalse();
        assertThat(DossierWorkflowCatalog.knows("CRM_LEAD_BUY", "CRM_NEGOTIATION")).isFalse();
    }
}
