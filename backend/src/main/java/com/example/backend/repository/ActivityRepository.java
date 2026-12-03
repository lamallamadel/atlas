package com.example.backend.repository;

import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.enums.ActivityVisibility;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ActivityRepository extends JpaRepository<ActivityEntity, Long> {

    /**
     * Première action humaine sur chaque dossier (indice de performance) : activités saisies par un
     * membre de l'agence, hors traces automatiques ({@code system}, visiteur anonyme).
     */
    @Query(
            "SELECT a.dossier.id, MIN(a.createdAt) FROM ActivityEntity a WHERE a.dossier.id IN :ids"
                    + " AND a.type IN :types AND a.createdBy IS NOT NULL"
                    + " AND a.createdBy NOT IN ('system', 'anonymousUser') GROUP BY a.dossier.id")
    List<Object[]> findFirstHumanActivity(
            @Param("ids") java.util.Collection<Long> ids,
            @Param("types")
                    java.util.Collection<com.example.backend.entity.enums.ActivityType> types);

    Page<ActivityEntity> findByDossierIdOrderByCreatedAtDesc(Long dossierId, Pageable pageable);

    @Query(
            "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :dossierId AND a.visibility = :visibility ORDER BY a.createdAt DESC")
    Page<ActivityEntity> findByDossierIdAndVisibility(
            @Param("dossierId") Long dossierId,
            @Param("visibility") ActivityVisibility visibility,
            Pageable pageable);

    @Query(
            "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :dossierId AND a.createdAt BETWEEN :startDate AND :endDate ORDER BY a.createdAt DESC")
    Page<ActivityEntity> findByDossierIdAndCreatedAtBetween(
            @Param("dossierId") Long dossierId,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable);

    @Query(
            "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :dossierId AND a.visibility = :visibility AND a.createdAt BETWEEN :startDate AND :endDate ORDER BY a.createdAt DESC")
    Page<ActivityEntity> findByDossierIdAndVisibilityAndCreatedAtBetween(
            @Param("dossierId") Long dossierId,
            @Param("visibility") ActivityVisibility visibility,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable);

    @Query(
            "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :dossierId AND a.visibility = :visibility ORDER BY a.createdAt DESC")
    List<ActivityEntity> findByDossierIdAndVisibilityOrderByCreatedAtDesc(
            @Param("dossierId") Long dossierId, @Param("visibility") ActivityVisibility visibility);

    void deleteByDossier_Id(Long dossierId);

    /** Activités d'un type pour un dossier, de la plus récente à la plus ancienne (appels). */
    List<ActivityEntity> findByDossierIdAndTypeOrderByCreatedAtDesc(
            Long dossierId, com.example.backend.entity.enums.ActivityType type);
}
