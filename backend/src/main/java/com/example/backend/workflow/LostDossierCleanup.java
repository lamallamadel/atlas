package com.example.backend.workflow;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.ClientAppointmentRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.AppointmentRequestStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.ClientAppointmentRequestRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.service.AppointmentService;
import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Un dossier perdu n'attend plus rien : ses rendez-vous à venir sont annulés, les demandes du
 * client déclinées et ses tâches encore à faire annulées. Dans la transaction du passage.
 */
@Component
public class LostDossierCleanup {

    static final String CLOSED_ANSWER = "Votre dossier est clôturé.";

    private final AppointmentRepository appointments;
    private final AppointmentService appointmentService;
    private final ClientAppointmentRequestRepository requests;
    private final TaskRepository tasks;

    public LostDossierCleanup(
            AppointmentRepository appointments,
            AppointmentService appointmentService,
            ClientAppointmentRequestRepository requests,
            TaskRepository tasks) {
        this.appointments = appointments;
        this.appointmentService = appointmentService;
        this.requests = requests;
        this.tasks = tasks;
    }

    @EventListener
    public void onStatus(DossierStatusChangedEvent event) {
        Dossier d = event.getDossier();
        if (d == null || d.getId() == null || event.getToStatus() != DossierStatus.LOST) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (AppointmentEntity a : appointments.findByDossier_Id(d.getId())) {
            if (AppointmentStatus.PLANNED.contains(a.getStatus())
                    && a.getStartTime() != null
                    && a.getStartTime().isAfter(now)) {
                appointmentService.updateCancelledByClosing(a.getId());
            }
        }
        for (ClientAppointmentRequest r :
                requests.findByOrgIdAndDossierIdOrderByCreatedAtDesc(d.getOrgId(), d.getId())) {
            if (r.getStatus() == AppointmentRequestStatus.PENDING) {
                r.setStatus(AppointmentRequestStatus.DECLINED);
                r.setAgentResponse(CLOSED_ANSWER);
                r.setRespondedAt(now);
                r.setRespondedBy(CurrentUser.id().orElse(null));
                requests.save(r);
            }
        }
        for (TaskEntity t :
                tasks.findByOrgIdAndDossierIdAndStatusIn(
                        d.getOrgId(),
                        d.getId(),
                        List.of(TaskStatus.TODO, TaskStatus.IN_PROGRESS))) {
            t.setStatus(TaskStatus.CANCELLED);
            tasks.save(t);
        }
    }
}
