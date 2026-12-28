package com.example.backend.oauthapps;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthOrgPolicyRepository extends JpaRepository<OAuthOrgPolicy, Long> {

    Optional<OAuthOrgPolicy> findByOrgId(String orgId);
}
