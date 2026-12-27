package com.example.backend.workflow;

import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.event.AppointmentCreatedEvent;
import com.example.backend.exception.WorkflowValidationException;
import com.example.backend.service.DossierService;
import com.example.backend.service.DossierStatusTransitionService;
import com.example.backend.service.WorkflowValidationService;
import java.time.LocalDateTime;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Le statut suit le travail de l'agent : un client joint au téléphone n'est plus « Nouveau », une
 * visite fixée fait passer le dossier à « Visite planifiée ». Un passage que les règles de l'agence
 * refusent, ou soumettent à un manager, n'est jamais fait à la place de l'agent.
 */
@Component
public class DossierProgress {

    private final DossierService dossiers;
    private final DossierStatusTransitionService transitions;
    private final WorkflowValidationService validation;

    public DossierProgress(
            DossierService dossiers,
            DossierStatusTransitionService transitions,
            WorkflowValidationService validation) {
        this.dossiers = dossiers;
        this.transitions = transitions;
        this.validation = validation;
    }

    /** Client joint : le dossier est pris en charge. */
    public void contacted(Dossier dossier) {
        if (DossierStatusCodes.CRM_NEW.equals(code(dossier))) {
            advance(dossier, DossierStatusCodes.CRM_QUALIFYING, "Client joint au téléphone");
        }
    }

    /** Dans la transaction du rendez-vous : les deux sont enregistrés, ou aucun. */
    @EventListener
    public void onAppointment(AppointmentCreatedEvent event) {
        AppointmentEntity a = event.getAppointment();
        Dossier dossier = a.getDossier();
        if (dossier == null
                || a.getStatus() != AppointmentStatus.SCHEDULED
                || a.getStartTime() == null
                || !a.getStartTime().isAfter(LocalDateTime.now())) {
            return;
        }
        String reason = "Rendez-vous planifié";
        // De « Qualification », les règles passent par « Qualifié ».
        if (DossierStatusCodes.CRM_QUALIFYING.equals(code(dossier))
                && !allowed(dossier, DossierStatusCodes.CRM_VISIT_PLANNED)) {
            advance(dossier, DossierStatusCodes.CRM_QUALIFIED, reason);
        }
        advance(dossier, DossierStatusCodes.CRM_VISIT_PLANNED, reason);
    }

    private void advance(Dossier dossier, String to, String reason) {
        if (!allowed(dossier, to)) {
            return;
        }
        DossierStatusPatchRequest patch = new DossierStatusPatchRequest();
        patch.setStatusCode(to);
        patch.setReason(reason);
        dossiers.patchStatus(dossier.getId(), patch);
    }

    private boolean allowed(Dossier dossier, String to) {
        if (!transitions.workflowAllows(dossier, to)) {
            return false;
        }
        try {
            DossierWorkflow workflow = validation.checkTransition(dossier, code(dossier), to);
            return !WorkflowValidationService.requiresApproval(workflow, code(dossier), to);
        } catch (WorkflowValidationException e) {
            return false;
        }
    }

    private static String code(Dossier dossier) {
        return dossier.getStatusCode() != null && !dossier.getStatusCode().isBlank()
                ? DossierStatusCodes.normalize(dossier.getStatusCode())
                : DossierStatusCodes.toCode(dossier.getStatus());
    }
}
