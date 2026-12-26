package com.example.backend.deals;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ContactOpportunityRepository
        extends JpaRepository<ContactOpportunityEntity, Long> {

    List<ContactOpportunityEntity> findByOpportunityIdOrderById(Long opportunityId);

    boolean existsByContactId(Long contactId);
}
