package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BillingPartyRepository extends JpaRepository<BillingParty, Long> {

    List<BillingParty> findTop50ByLegalNameContainingIgnoreCaseOrderByLegalNameAsc(String q);
}
