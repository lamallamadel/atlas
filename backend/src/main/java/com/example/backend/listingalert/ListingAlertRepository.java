package com.example.backend.listingalert;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
