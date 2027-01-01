package com.example.backend.valuation;

import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValuationPdfRepository extends JpaRepository<ValuationPdf, Long> {

    long countByOrgIdAndCreatedAtGreaterThanEqual(String orgId, LocalDateTime since);

    long countByOrgIdAndValuationId(String orgId, Long valuationId);
}
