package com.example.backend.closing;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.event.DossierStatusChangedEvent;
import com.example.backend.repository.TaskRepository;
import java.util.Objects;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * L'affaire est conclue : les tâches des conditions suspensives encore en attente n'ont plus
 * d'objet. Les autres tâches de l'agent restent. Dans la transaction du passage.
 */
@Component
public class WonDossierConditions {

    private final ClosingConditionRepository conditions;
    private final TaskRepository tasks;

    public WonDossierConditions(ClosingConditionRepository conditions, TaskRepository tasks) {
        this.conditions = conditions;
        this.tasks = tasks;
    }

    @EventListener
    public void onStatus(DossierStatusChangedEvent event) {
        Dossier d = event.getDossier();
        if (d == null || d.getId() == null || event.getToStatus() != DossierStatus.WON) {
            return;
        }
        conditions.findByDossierIdOrderByPositionAscIdAsc(d.getId()).stream()
                .filter(c -> ClosingConditionEntity.PENDING.equals(c.getStatus()))
                .map(ClosingConditionEntity::getTaskId)
                .filter(Objects::nonNull)
                .forEach(
                        id ->
                                tasks.findById(id)
                                        .filter(
                                                t ->
                                                        t.getStatus() == TaskStatus.TODO
                                                                || t.getStatus()
                                                                        == TaskStatus.IN_PROGRESS)
                                        .ifPresent(
                                                t -> {
                                                    t.setStatus(TaskStatus.CANCELLED);
                                                    tasks.save(t);
                                                }));
    }
}
