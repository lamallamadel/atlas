package com.example.backend.integrations;

import com.example.backend.integrations.IntegrationFeedEntity.Kind;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationFeedRepository extends JpaRepository<IntegrationFeedEntity, Long> {

    Optional<IntegrationFeedEntity> findByToken(String token);

    Optional<IntegrationFeedEntity> findFirstByOrgIdAndKindAndUserIdIsNull(String orgId, Kind kind);

    Optional<IntegrationFeedEntity> findFirstByOrgIdAndKindAndUserId(
            String orgId, Kind kind, String userId);
}
