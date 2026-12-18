package com.example.backend.integrations.connections;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationTesterRepository extends JpaRepository<IntegrationTester, Long> {

    boolean existsByProviderAndProductAndEmail(
            IntegrationProvider provider, IntegrationProduct product, String email);

    List<IntegrationTester> findByProviderAndProductOrderByEmailAsc(
            IntegrationProvider provider, IntegrationProduct product);
}
