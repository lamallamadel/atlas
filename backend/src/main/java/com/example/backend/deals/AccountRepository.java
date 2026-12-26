package com.example.backend.deals;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {

    List<AccountEntity> findByOpportunityIdOrderById(Long opportunityId);

    List<AccountEntity> findByCustomerIdInOrderByOpenedAtDesc(Collection<Long> customerIds);

    boolean existsByCustomerId(Long customerId);
}
