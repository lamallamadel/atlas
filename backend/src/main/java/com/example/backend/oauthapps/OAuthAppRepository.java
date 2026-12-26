package com.example.backend.oauthapps;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthAppRepository extends JpaRepository<OAuthApp, Long> {

    List<OAuthApp> findByOrgIdAndKindAndStatusOrderByIdAsc(
            String orgId, OAuthAppKind kind, OAuthAppStatus status);

    List<OAuthApp> findByKindAndStatus(OAuthAppKind kind, OAuthAppStatus status);

    Optional<OAuthApp> findByIdAndOrgId(Long id, String orgId);

    Optional<OAuthApp> findByClientId(String clientId);

    long countByOrgIdAndKindAndStatus(String orgId, OAuthAppKind kind, OAuthAppStatus status);

    boolean existsByOrgIdAndAssistantAndStatus(
            String orgId, McpAssistant assistant, OAuthAppStatus status);
}
