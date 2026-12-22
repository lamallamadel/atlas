package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeePaymentRepository extends JpaRepository<FeePayment, Long> {

    List<FeePayment> findByRequestIdOrderByIdAsc(Long requestId);

    List<FeePayment> findByOrgIdAndStatusOrderByIdAsc(String orgId, PaymentStatus status);
}
