package com.example.backend.deals;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<AccountEntity, Long> {

    List<AccountEntity> findByOpportunityIdOrderById(Long opportunityId);

    List<AccountEntity> findByCustomerIdInOrderByOpenedAtDesc(Collection<Long> customerIds);

    /** Verrou : deux demandes simultanées ne facturent pas deux fois le même mois. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AccountEntity a WHERE a.id = :id")
    Optional<AccountEntity> lockById(@Param("id") Long id);

    boolean existsByCustomerId(Long customerId);
}
