package com.example.backend.repository;

import com.example.backend.entity.AppointmentEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AppointmentRepository
        extends JpaRepository<AppointmentEntity, Long>,
                JpaSpecificationExecutor<AppointmentEntity> {

    /** Liste de l'agenda : le dossier (nom du client) est lu dans la même requête. */
    @Override
    @EntityGraph(attributePaths = "dossier")
    Page<AppointmentEntity> findAll(Specification<AppointmentEntity> spec, Pageable pageable);

    @Query(
            "SELECT a FROM AppointmentEntity a WHERE a.assignedTo = :assignedTo "
                    + "AND a.id != :excludeId "
                    + "AND ((a.startTime < :endTime AND a.endTime > :startTime))")
    List<AppointmentEntity> findOverlappingAppointments(
            @Param("assignedTo") String assignedTo,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime,
            @Param("excludeId") Long excludeId);

    @Query(
            "SELECT a FROM AppointmentEntity a WHERE a.status = :status "
                    + "AND a.reminderSent = false "
                    + "AND a.startTime BETWEEN :windowStart AND :windowEnd")
    List<AppointmentEntity> findAppointmentsForReminder(
            @Param("status") com.example.backend.entity.enums.AppointmentStatus status,
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd);

    @Query(
            "SELECT COUNT(a) FROM AppointmentEntity a WHERE a.dossier.id = :dossierId "
                    + "AND a.status = :status "
                    + "AND a.startTime < :beforeDate")
    Long countByDossierIdAndStatusAndStartTimeBefore(
            @Param("dossierId") Long dossierId,
            @Param("status") com.example.backend.entity.enums.AppointmentStatus status,
            @Param("beforeDate") LocalDateTime beforeDate);

    @Query(
            "SELECT a FROM AppointmentEntity a WHERE a.status = :status "
                    + "AND a.startTime BETWEEN :windowStart AND :windowEnd "
                    + "AND a.reminderSent = true")
    List<AppointmentEntity> findAppointmentsForAdditionalReminder(
            @Param("status") com.example.backend.entity.enums.AppointmentStatus status,
            @Param("windowStart") LocalDateTime windowStart,
            @Param("windowEnd") LocalDateTime windowEnd);

    /** Rendez-vous d'un contact (visites du propriétaire). */
    List<AppointmentEntity> findByDossier_Id(Long dossierId);

    /** Rendez-vous d'un membre de l'agence sur une période (synchronisation d'agenda). */
    @Query(
            "SELECT a FROM AppointmentEntity a WHERE a.orgId = :orgId AND a.assignedTo = :user"
                    + " AND a.startTime >= :from AND a.startTime < :to")
    List<AppointmentEntity> findForAgent(
            @Param("orgId") String orgId,
            @Param("user") String user,
            @Param("from") java.time.LocalDateTime from,
            @Param("to") java.time.LocalDateTime to);
}
