package com.example.backend.valuation;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValuationRepository extends JpaRepository<Valuation, Long> {

    Optional<Valuation> findFirstByOrgIdAndAnnonceIdOrderByCreatedAtDescIdDesc(
            String orgId, Long annonceId);

    long countByOrgIdAndAnnonceId(String orgId, Long annonceId);

    Optional<Valuation> findFirstByOrgIdAndMandateRequestIdOrderByCreatedAtDescIdDesc(
            String orgId, Long mandateRequestId);

    long countByOrgIdAndMandateRequestId(String orgId, Long mandateRequestId);

    long countByOrgIdAndCreatedAtGreaterThanEqual(String orgId, LocalDateTime since);

    long countByOrgIdAndMedianIsNullAndCreatedAtGreaterThanEqual(String orgId, LocalDateTime since);
}
