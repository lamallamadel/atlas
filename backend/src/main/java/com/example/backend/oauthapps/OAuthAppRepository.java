package com.example.backend.oauthapps;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthAppRepository extends JpaRepository<OAuthApp, Long> {

    List<OAuthApp> findByOrgIdAndStatusOrderByIdAsc(String orgId, OAuthAppStatus status);

    Optional<OAuthApp> findByIdAndOrgId(Long id, String orgId);

    Optional<OAuthApp> findByClientId(String clientId);

    long countByOrgIdAndStatus(String orgId, OAuthAppStatus status);
}
