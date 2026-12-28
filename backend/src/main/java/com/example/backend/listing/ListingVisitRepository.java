package com.example.backend.listing;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Rendez-vous à venir qui concernent une annonce. */
public interface ListingVisitRepository extends Repository<AppointmentEntity, Long> {

    record Row(
            Long annonceId,
            Long appointmentId,
            Long dossierId,
            String clientName,
            LocalDateTime startTime,
            String location,
            String owner) {}

    /**
     * Visite planifiée avec un acheteur compatible, ou rendez-vous d'un dossier ouvert pour ce bien
     * (demande du portail).
     */
    @Query(
            "SELECT new com.example.backend.listing.ListingVisitRepository$Row("
                    + "an.id, a.id, d.id, d.leadName, a.startTime, a.location,"
                    + " COALESCE(NULLIF(a.assignedTo, ''), NULLIF(d.assignedTo, ''), a.createdBy))"
                    + " FROM AppointmentEntity a JOIN a.dossier d, Annonce an"
                    + " WHERE a.orgId = :org AND an.orgId = :org AND an.id IN :ids"
                    + " AND a.startTime > :now AND a.status IN :statuses"
                    + " AND ((d.annonceId = an.id AND NOT EXISTS (SELECT o.id FROM"
                    + " AnnonceDossierMatch o WHERE o.visitAppointmentId = a.id AND o.annonceId <>"
                    + " an.id))"
                    + " OR EXISTS (SELECT m.id FROM AnnonceDossierMatch m WHERE"
                    + " m.visitAppointmentId = a.id AND m.annonceId = an.id))")
    List<Row> upcoming(
            @Param("org") String org,
            @Param("ids") Collection<Long> ids,
            @Param("statuses") Collection<AppointmentStatus> statuses,
            @Param("now") LocalDateTime now);
}
