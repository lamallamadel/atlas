package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeeInvoiceRequestRepository extends JpaRepository<FeeInvoiceRequest, Long> {

    List<FeeInvoiceRequest> findByDossierIdOrderByIdAsc(Long dossierId);

    List<FeeInvoiceRequest> findByCreditedRequestId(Long creditedRequestId);

    List<FeeInvoiceRequest> findByOrgIdAndStatusIn(
            String orgId, java.util.Collection<FeeRequestStatus> statuses);
}
