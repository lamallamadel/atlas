package com.example.backend.visits;

import com.example.backend.entity.enums.AppointmentStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VisitBookingRepository extends JpaRepository<VisitBookingEntity, Long> {

    Optional<VisitBookingEntity> findByToken(String token);

    Optional<VisitBookingEntity> findByAppointmentId(Long appointmentId);

    /** Réservations encore à venir d'un numéro (plafond anti-abus). */
    long countByPhoneAndStatusAndStartTimeAfter(String phone, String status, LocalDateTime after);

    boolean existsByPhoneAndAnnonceIdAndStatusAndStartTimeAfter(
            String phone, Long annonceId, String status, LocalDateTime after);

    /** Rendez-vous des agents qui chevauchent la fenêtre : (agent, début, fin). */
    @Query(
            "SELECT a.assignedTo, a.startTime, a.endTime FROM AppointmentEntity a"
                    + " WHERE a.orgId = :orgId AND a.assignedTo IN :agents"
                    + " AND a.status <> :cancelled AND a.startTime < :to AND a.endTime > :from")
    List<Object[]> findBusy(
            @Param("orgId") String orgId,
            @Param("agents") Collection<String> agents,
            @Param("cancelled") AppointmentStatus cancelled,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
