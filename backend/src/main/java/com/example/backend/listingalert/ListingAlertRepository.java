package com.example.backend.listingalert;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ListingAlertRepository extends JpaRepository<ListingAlert, Long> {

    List<ListingAlert> findByOrgIdAndAnnonceIdAndStatus(
            String orgId, Long annonceId, ListingAlertStatus status);

    List<ListingAlert> findByOrgIdAndAnnonceIdOrderByDetectedAtDescIdDesc(
            String orgId, Long annonceId);

    List<ListingAlert> findByOrgIdAndStatusOrderByDetectedAtDescIdDesc(
            String orgId, ListingAlertStatus status, Pageable page);

    List<ListingAlert> findByOrgIdOrderByDetectedAtDescIdDesc(String orgId, Pageable page);

    /**
     * Alertes ouvertes d'une nature qui relèvent la même chose, ici : « doublon de telle annonce ».
     */
    List<ListingAlert> findByOrgIdAndKindAndStatusAndSignature(
            String orgId, ListingAlertKind kind, ListingAlertStatus status, String signature);

    boolean existsByOrgIdAndAnnonceIdAndKindAndStatusAndSignature(
            String orgId,
            Long annonceId,
            ListingAlertKind kind,
            ListingAlertStatus status,
            String signature);

    /** Alerte ouverte sur le flux d'un portail : une au plus par agence et par portail. */
    List<ListingAlert> findByOrgIdAndPortalAndKindAndStatus(
            String orgId,
            ListingAlertRules.Portal portal,
            ListingAlertKind kind,
            ListingAlertStatus status);

    boolean existsByOrgIdAndPortalAndKindAndStatusAndSignature(
            String orgId,
            ListingAlertRules.Portal portal,
            ListingAlertKind kind,
            ListingAlertStatus status,
            String signature);

    /** Toutes les alertes ouvertes d'une agence : le contrôle de nuit clôt celles sans objet. */
    List<ListingAlert> findByOrgIdAndStatus(String orgId, ListingAlertStatus status);

    long countByOrgIdAndStatus(String orgId, ListingAlertStatus status);

    long countByOrgIdAndDetectedAtGreaterThanEqual(String orgId, LocalDateTime since);

    long countByOrgIdAndStatusAndClosedAtGreaterThanEqual(
            String orgId, ListingAlertStatus status, LocalDateTime since);

    /** Agences qui ont une alerte ouverte : le contrôle de nuit passe aussi chez elles. */
    @Query("select distinct a.orgId from ListingAlert a where a.status = :status")
    List<String> findOrgIdsByStatus(@Param("status") ListingAlertStatus status);
}
