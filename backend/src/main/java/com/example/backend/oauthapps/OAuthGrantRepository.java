package com.example.backend.oauthapps;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthGrantRepository extends JpaRepository<OAuthGrant, Long> {

    List<OAuthGrant> findByOrgIdAndAppIdAndRevokedAtIsNull(String orgId, Long appId);
}
