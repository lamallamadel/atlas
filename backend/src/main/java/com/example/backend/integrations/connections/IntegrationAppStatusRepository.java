package com.example.backend.integrations.connections;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationAppStatusRepository extends JpaRepository<IntegrationAppStatus, Long> {

    Optional<IntegrationAppStatus> findByProviderAndProduct(
            IntegrationProvider provider, IntegrationProduct product);
}
