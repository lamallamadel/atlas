package com.example.backend.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.service.DossierStatusTransitionService;
import org.junit.jupiter.api.Test;

/**
 * Changements de statut faits par le système (qualification automatique, signature électronique) :
 * ils suivent le workflow du type de dossier, sans code du pipeline des leads sur une démo B2B ou
 * un mandat.
 */
class SystemTransitionGuardTest {

    private final DossierStatusTransitionService service =
            new DossierStatusTransitionService(null, null, null, null);

    private static Dossier at(String caseType, DossierStatus status, String code) {
        Dossier d = new Dossier();
        d.setOrgId("ORG-1");
        d.setCaseType(caseType);
        d.setStatus(status);
        d.setStatusCode(code);
        return d;
    }

    @Test
    void autoQualification_onlyOnLeadsStillNew() {
        assertThat(
                        service.workflowAllows(
                                at("CRM_LEAD_BUY", DossierStatus.NEW, "CRM_NEW"), "CRM_QUALIFYING"))
                .isTrue();
        assertThat(service.workflowAllows(at(null, DossierStatus.NEW, null), "CRM_QUALIFYING"))
                .isTrue();
        assertThat(
                        service.workflowAllows(
                                at("CRM_LEAD_B2B_DEMO", DossierStatus.NEW, "B2B_NEW"),
                                "CRM_QUALIFYING"))
                .isFalse();
        assertThat(
                        service.workflowAllows(
                                at("CRM_MANDATE_SALE", DossierStatus.NEW, "CRM_MANDATE_PENDING"),
                                "CRM_QUALIFYING"))
                .isFalse();
    }

    @Test
    void signature_movesToVisitOnlyWhereTheWorkflowAllowsIt() {
        assertThat(
                        service.workflowAllows(
                                at("CRM_LEAD_BUY", DossierStatus.QUALIFIED, "CRM_QUALIFIED"),
                                "CRM_VISIT_PLANNED"))
                .isTrue();
        assertThat(
                        service.workflowAllows(
                                at("CRM_MANDATE_SALE", DossierStatus.QUALIFIED, "CRM_LISTED"),
                                "CRM_VISIT_PLANNED"))
                .isTrue();
        assertThat(
                        service.workflowAllows(
                                at("CRM_MANDATE_SALE", DossierStatus.NEW, "CRM_MANDATE_PENDING"),
                                "CRM_VISIT_PLANNED"))
                .isFalse();
        assertThat(
                        service.workflowAllows(
                                at("CRM_LEAD_BUY", DossierStatus.WON, "CRM_CLOSED_WON"),
                                "CRM_VISIT_PLANNED"))
                .isFalse();
    }

    @Test
    void transitionsReservedToManagers_areNeverTakenBySystem() {
        assertThat(
                        service.workflowAllows(
                                at("CRM_LEAD_B2B_DEMO", DossierStatus.QUALIFIED, "B2B_QUALIFIED"),
                                "B2B_NEW"))
                .isFalse();
    }
}
