package com.example.backend.billing;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgencyInvoiceRepository extends JpaRepository<AgencyInvoiceEntity, Long> {

    List<AgencyInvoiceEntity> findByOrgIdOrderByIssuedAtDescIdDesc(String orgId);

    List<AgencyInvoiceEntity> findByOrgIdAndStatus(String orgId, InvoiceStatus status);

    List<AgencyInvoiceEntity> findByStatusOrderByDueAtAsc(InvoiceStatus status);

    Optional<AgencyInvoiceEntity> findByStripeInvoiceId(String stripeInvoiceId);
}
