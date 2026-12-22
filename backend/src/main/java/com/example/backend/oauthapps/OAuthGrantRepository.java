package com.example.backend.oauthapps;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthGrantRepository extends JpaRepository<OAuthGrant, Long> {

    List<OAuthGrant> findByOrgIdAndAppIdAndRevokedAtIsNull(String orgId, Long appId);

    Optional<OAuthGrant> findFirstByAppIdAndSubjectOrderByIdDesc(Long appId, String subject);

    Optional<OAuthGrant> findFirstByAppIdAndSubjectIsNullOrderByIdDesc(Long appId);
}
