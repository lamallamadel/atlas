package com.example.backend.learning;

import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NextActionSignalRepository extends JpaRepository<NextActionSignalEntity, Long> {

    List<NextActionSignalEntity> findByOrgIdAndResolvedAtIsNull(String orgId);

    List<NextActionSignalEntity> findByDossierIdAndResolvedAtIsNullOrderByDetectedAtAsc(
            Long dossierId);

    List<NextActionSignalEntity> findByOrgIdAndDetectedAtGreaterThanEqual(
            String orgId, LocalDateTime since);

    /** Organisations qui ont des dossiers ouverts récents (détection planifiée). */
    @Query(
            "SELECT DISTINCT d.orgId FROM Dossier d WHERE d.status NOT IN :closed"
                    + " AND d.createdAt >= :since")
    List<String> findOrgsWithOpenDossiers(
            @Param("closed") Collection<DossierStatus> closed, @Param("since") LocalDateTime since);

    @Query(
            "SELECT d FROM Dossier d WHERE d.orgId = :orgId AND d.status NOT IN :closed"
                    + " AND d.createdAt >= :since")
    List<Dossier> findOpenDossiers(
            @Param("orgId") String orgId,
            @Param("closed") Collection<DossierStatus> closed,
            @Param("since") LocalDateTime since);

    /** Entrée dans l'étape actuelle : dernier changement de statut de chaque dossier. */
    @Query(
            "SELECT h.dossierId, MAX(h.transitionedAt) FROM DossierStatusHistory h"
                    + " WHERE h.dossierId IN :ids GROUP BY h.dossierId")
    List<Object[]> findLastTransitions(@Param("ids") Collection<Long> ids);

    /** Statut actuel des dossiers (pour résoudre les suggestions des dossiers clos ou sortis). */
    @Query("SELECT d.id, d.status FROM Dossier d WHERE d.id IN :ids")
    List<Object[]> findStatuses(@Param("ids") Collection<Long> ids);
}
