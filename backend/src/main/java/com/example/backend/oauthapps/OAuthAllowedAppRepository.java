package com.example.backend.oauthapps;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthAllowedAppRepository extends JpaRepository<OAuthAllowedApp, Long> {

    Optional<OAuthAllowedApp> findByOrgIdAndAppId(String orgId, Long appId);

    boolean existsByOrgIdAndAppId(String orgId, Long appId);

    List<OAuthAllowedApp> findByOrgId(String orgId);
}
