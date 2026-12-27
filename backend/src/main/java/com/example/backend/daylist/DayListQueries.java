package com.example.backend.daylist;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.entity.enums.TaskStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Lectures de la liste du jour, en JPQL : le filtre d'agence et « mes dossiers » s'appliquent.
 * {@code user} vide : toute l'agence.
 */
interface DayListQueries extends Repository<Dossier, Long> {

    String CONTACTED =
            "EXISTS (SELECT a.id FROM ActivityEntity a WHERE a.dossier = d AND a.type IN :contact"
                    + " AND a.createdBy NOT IN ('system', 'anonymousUser'))";

    String WRITTEN =
            "EXISTS (SELECT m.id FROM MessageEntity m WHERE m.dossier = d AND m.direction = :out)";

    String VISIT_AHEAD =
            "EXISTS (SELECT r.id FROM AppointmentEntity r WHERE r.dossier = d"
                    + " AND r.status IN :planned AND r.startTime > :now)";

    /** Nouveaux clients que personne n'a encore appelés ni recontactés, le plus ancien d'abord. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :org AND d.status = :fresh"
                    + " AND (:user = '' OR d.assignedTo = :user OR d.assignedTo IS NULL)"
                    + " AND NOT "
                    + CONTACTED
                    + " AND NOT "
                    + WRITTEN
                    + " AND NOT "
                    + VISIT_AHEAD
                    + " ORDER BY d.createdAt ASC")
    List<Dossier> unanswered(
            @Param("org") String org,
            @Param("user") String user,
            @Param("fresh") DossierStatus fresh,
            @Param("contact") Collection<ActivityType> contact,
            @Param("out") MessageDirection out,
            @Param("planned") Collection<AppointmentStatus> planned,
            @Param("now") LocalDateTime now,
            Pageable page);

    /** Clients déjà contactés, sans nouvelle depuis {@code before} et sans suite prévue. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :org AND d.status IN :open"
                    + " AND (:user = '' OR d.assignedTo = :user)"
                    + " AND (d.status <> :fresh OR "
                    + CONTACTED
                    + " OR "
                    + WRITTEN
                    + ") AND COALESCE((SELECT MAX(l.createdAt) FROM ActivityEntity l WHERE"
                    + " l.dossier = d), d.createdAt) < :before AND NOT "
                    + VISIT_AHEAD
                    + " AND NOT EXISTS (SELECT t.id FROM TaskEntity t WHERE t.dossierId = d.id"
                    + " AND t.status IN :todo AND t.dueDate > :now)"
                    + " ORDER BY d.updatedAt ASC")
    List<Dossier> silent(
            @Param("org") String org,
            @Param("user") String user,
            @Param("open") Collection<DossierStatus> open,
            @Param("fresh") DossierStatus fresh,
            @Param("contact") Collection<ActivityType> contact,
            @Param("out") MessageDirection out,
            @Param("planned") Collection<AppointmentStatus> planned,
            @Param("todo") Collection<TaskStatus> todo,
            @Param("before") LocalDateTime before,
            @Param("now") LocalDateTime now,
            Pageable page);

    @Query(
            "SELECT t FROM TaskEntity t WHERE t.orgId = :org AND t.status IN :todo"
                    + " AND t.dueDate < :before AND (:user = '' OR t.assignedTo = :user)"
                    + " ORDER BY t.dueDate ASC")
    List<TaskEntity> tasksDue(
            @Param("org") String org,
            @Param("user") String user,
            @Param("todo") Collection<TaskStatus> todo,
            @Param("before") LocalDateTime before,
            Pageable page);

    @Query(
            "SELECT r FROM AppointmentEntity r JOIN FETCH r.dossier d WHERE r.orgId = :org"
                    + " AND r.status IN :planned AND r.startTime >= :from AND r.startTime < :to"
                    + " AND (:user = '' OR r.assignedTo = :user"
                    + " OR (r.assignedTo IS NULL AND d.assignedTo = :user))"
                    + " ORDER BY r.startTime ASC")
    List<AppointmentEntity> appointments(
            @Param("org") String org,
            @Param("user") String user,
            @Param("planned") Collection<AppointmentStatus> planned,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable page);
}
