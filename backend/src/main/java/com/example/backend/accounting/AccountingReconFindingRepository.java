package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingReconFindingRepository
        extends JpaRepository<AccountingReconFinding, Long> {

    List<AccountingReconFinding> findByOrgIdAndResolvedAtIsNullOrderByIdAsc(String orgId);

    List<AccountingReconFinding> findByRequestIdAndResolvedAtIsNull(Long requestId);
}
