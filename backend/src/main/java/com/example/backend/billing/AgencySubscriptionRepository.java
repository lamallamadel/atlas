package com.example.backend.billing;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgencySubscriptionRepository
        extends JpaRepository<AgencySubscriptionEntity, Long> {

    Optional<AgencySubscriptionEntity> findByOrgId(String orgId);

    Optional<AgencySubscriptionEntity> findByStripeSubscriptionId(String stripeSubscriptionId);

    Optional<AgencySubscriptionEntity> findByStripeCustomerId(String stripeCustomerId);

    List<AgencySubscriptionEntity> findAllByOrderByOrgIdAsc();
}
