package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Lectures du parcours des dossiers (cohortes d'arrivée). */
public interface JourneyQueries extends Repository<Dossier, Long> {

    /** Dossiers arrivés dans l'agence sur la période, hors démos B2B de la plateforme. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :orgId AND d.createdAt >= :from"
                    + " AND d.createdAt < :to AND (d.caseType IS NULL OR d.caseType <> :excluded)")
    List<Dossier> findArrived(
            @Param("orgId") String orgId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("excluded") String excludedCaseType);

    /** Premier rendez-vous de chaque dossier : (dossier, date de création). */
    @Query(
            "SELECT a.dossier.id, MIN(a.createdAt) FROM AppointmentEntity a"
                    + " WHERE a.dossier.id IN :ids GROUP BY a.dossier.id")
    List<Object[]> findFirstAppointment(@Param("ids") Collection<Long> ids);

    /** Dossiers dont une visite a été réservée en ligne (phase 4). */
    @Query("SELECT DISTINCT v.dossierId FROM VisitBookingEntity v WHERE v.dossierId IN :ids")
    List<Long> findBookedOnline(@Param("ids") Collection<Long> ids);
}
