package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.DossierStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DossierOutcomeRepository extends JpaRepository<DossierOutcomeEntity, Long> {

    Optional<DossierOutcomeEntity> findByDossierId(Long dossierId);

    List<DossierOutcomeEntity> findByDossierIdIn(Collection<Long> dossierIds);

    /**
     * Échantillons d'entraînement d'une version de variables (toute la plateforme si non filtré).
     */
    List<DossierOutcomeEntity> findByLearnableTrueAndFeatureVersion(String featureVersion);

    /** Issues d'une agence closes depuis une date (analyse gagnés / perdus). */
    List<DossierOutcomeEntity> findByOrgIdAndClosedAtGreaterThanEqual(
            String orgId, LocalDateTime since);

    /**
     * Historique des statuts de dossiers, dans l'ordre : (dossier, code de départ, code d'arrivée,
     * statut de départ, date, statut d'arrivée).
     */
    @Query(
            "SELECT h.dossierId, h.fromCode, h.toCode, h.fromStatus, h.transitionedAt, h.toStatus"
                    + " FROM DossierStatusHistory h WHERE h.dossierId IN :ids"
                    + " ORDER BY h.dossierId, h.transitionedAt, h.id")
    List<Object[]> findHistory(@Param("ids") Collection<Long> dossierIds);

    // --- Rattrapage --------------------------------------------------------------------------

    /** Dossiers clos sans issue enregistrée. */
    @Query(
            "SELECT d FROM Dossier d WHERE d.status IN :closed AND NOT EXISTS"
                    + " (SELECT 1 FROM DossierOutcomeEntity o WHERE o.dossierId = d.id)"
                    + " ORDER BY d.id")
    List<Dossier> findClosedWithoutOutcome(
            @Param("closed") Collection<DossierStatus> closed, Pageable page);

    /**
     * Issues qui ne correspondent plus au statut du dossier (rouvert, ou passé de gagné à perdu).
     */
    @Query(
            "SELECT o FROM DossierOutcomeEntity o WHERE o.outcome = :outcome AND NOT EXISTS"
                    + " (SELECT 1 FROM Dossier d WHERE d.id = o.dossierId AND d.status = :status)")
    List<DossierOutcomeEntity> findStale(
            @Param("outcome") String outcome, @Param("status") DossierStatus status);

    /** Moment de la dernière clôture du dossier, d'après l'historique des statuts. */
    @Query(
            "SELECT MAX(h.transitionedAt) FROM DossierStatusHistory h WHERE h.dossierId = :id"
                    + " AND h.toStatus = :status")
    LocalDateTime findLastTransitionTo(
            @Param("id") Long dossierId, @Param("status") DossierStatus status);

    // --- Variables, dans la fenêtre [from, to) ----------------------------------------------

    @Query(
            "SELECT m.direction, COUNT(m) FROM MessageEntity m WHERE m.dossier.id = :id"
                    + " AND m.timestamp >= :from AND m.timestamp < :to GROUP BY m.direction")
    List<Object[]> countMessagesByDirection(
            @Param("id") Long dossierId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query(
            "SELECT MIN(m.timestamp) FROM MessageEntity m WHERE m.dossier.id = :id"
                    + " AND m.direction = com.example.backend.entity.enums.MessageDirection.OUTBOUND"
                    + " AND m.timestamp >= :from")
    LocalDateTime findFirstOutboundSince(
            @Param("id") Long dossierId, @Param("from") LocalDateTime from);

    /** Première action humaine (hors traces automatiques), comme l'indice de performance. */
    @Query(
            "SELECT MIN(a.createdAt) FROM ActivityEntity a WHERE a.dossier.id = :id"
                    + " AND a.type IN :types AND a.createdBy IS NOT NULL"
                    + " AND a.createdBy NOT IN ('system', 'anonymousUser') AND a.createdAt >= :from")
    LocalDateTime findFirstHumanActionSince(
            @Param("id") Long dossierId,
            @Param("types") Collection<ActivityType> types,
            @Param("from") LocalDateTime from);

    @Query(
            "SELECT COUNT(a) FROM AppointmentEntity a WHERE a.dossier.id = :id"
                    + " AND a.createdAt >= :from AND a.createdAt < :to")
    long countAppointmentsCreated(
            @Param("id") Long dossierId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    // --- Qualité des données -----------------------------------------------------------------

    /** Dossiers clos par statut, et combien portent une raison codée. */
    @Query(
            "SELECT d.status, COUNT(d), SUM(CASE WHEN (d.status ="
                    + " com.example.backend.entity.enums.DossierStatus.WON AND d.wonReason IS NOT"
                    + " NULL AND d.wonReason <> '') OR (d.status ="
                    + " com.example.backend.entity.enums.DossierStatus.LOST AND d.lossReason IS"
                    + " NOT NULL AND d.lossReason <> '') THEN 1 ELSE 0 END) FROM Dossier d WHERE"
                    + " d.status IN :closed AND (:orgId IS NULL OR d.orgId = :orgId) GROUP BY"
                    + " d.status")
    List<Object[]> closedStats(
            @Param("closed") Collection<DossierStatus> closed, @Param("orgId") String orgId);

    /** Issues enregistrées : (issue, exploitable, version, nombre). */
    @Query(
            "SELECT o.outcome, o.learnable, o.featureVersion, COUNT(o) FROM DossierOutcomeEntity o"
                    + " WHERE (:orgId IS NULL OR o.orgId = :orgId)"
                    + " GROUP BY o.outcome, o.learnable, o.featureVersion")
    List<Object[]> outcomeStats(@Param("orgId") String orgId);
}
