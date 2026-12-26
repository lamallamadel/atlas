package com.example.backend.deals;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OpportunityRepository extends JpaRepository<OpportunityEntity, Long> {

    java.util.Optional<OpportunityEntity> findFirstByOrgIdAndPropertyIdOrderByIdDesc(
            String orgId, Long propertyId);
}
