package com.example.backend.integrations.connections;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationOrgSettingRepository
        extends JpaRepository<IntegrationOrgSetting, Long> {

    List<IntegrationOrgSetting> findByOrgId(String orgId);

    Optional<IntegrationOrgSetting> findByOrgIdAndProviderAndProduct(
            String orgId, IntegrationProvider provider, IntegrationProduct product);
}
