package com.example.backend.repository;

import com.example.backend.entity.AnnonceReport;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AnnonceReportRepository extends JpaRepository<AnnonceReport, Long> {

    List<AnnonceReport> findByOrgIdAndAnnonceIdOrderByCreatedAtDesc(String orgId, Long annonceId);

    List<AnnonceReport> findByOrgIdAndStatusOrderByCreatedAtDesc(String orgId, String status);

    List<AnnonceReport> findByOrgIdOrderByCreatedAtDesc(String orgId);

    Optional<AnnonceReport> findByIdAndOrgId(Long id, String orgId);

    List<AnnonceReport> findByOrgIdAndAnnonceIdAndStatus(
            String orgId, Long annonceId, String status);

    long countByOrgIdAndAnnonceIdAndStatus(String orgId, Long annonceId, String status);

    List<AnnonceReport> findByAnnonceIdInOrderByCreatedAtDesc(Collection<Long> annonceIds);

    /**
     * Annonces signalées, la plus ancienne attente d'abord, pour la file de l'équipe Atlas. {@code
     * view} : OPEN (à traiter), DISMISSED (écarté par l'agence, annonce en ligne), HELD (suspendue
     * par Atlas), ALL.
     */
    @Query(
            value =
                    "select r.annonceId from AnnonceReport r join Annonce a on a.id = r.annonceId"
                            + VIEW
                            + " group by r.annonceId order by min(r.createdAt), r.annonceId",
            countQuery =
                    "select count(distinct r.annonceId) from AnnonceReport r join Annonce a on"
                            + " a.id = r.annonceId"
                            + VIEW)
    Page<Long> findReportedAnnonceIds(@Param("view") String view, Pageable page);

    String VIEW =
            " where :view = 'ALL'"
                    + " or (:view = 'OPEN' and r.status = 'OPEN')"
                    + " or (:view = 'HELD' and a.platformHeldAt is not null)"
                    + " or (:view = 'DISMISSED' and r.resolution = 'DISMISSED'"
                    + " and r.closedByPlatform = false and a.platformHeldAt is null"
                    + " and a.status = com.example.backend.entity.enums.AnnonceStatus.PUBLISHED)";

    /** Anti-doublon : même visiteur, même annonce, signalement encore ouvert et récent. */
    boolean existsByAnnonceIdAndIpAddressAndStatusAndCreatedAtAfter(
            Long annonceId, String ipAddress, String status, LocalDateTime after);
}
