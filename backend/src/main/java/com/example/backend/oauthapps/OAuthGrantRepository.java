package com.example.backend.oauthapps;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OAuthGrantRepository extends JpaRepository<OAuthGrant, Long> {

    List<OAuthGrant> findByOrgIdAndAppIdAndRevokedAtIsNull(String orgId, Long appId);

    Optional<OAuthGrant> findFirstByAppIdAndSubjectOrderByIdDesc(Long appId, String subject);

    Optional<OAuthGrant> findFirstByAppIdAndSubjectIsNullOrderByIdDesc(Long appId);

    List<OAuthGrant> findByOrgIdAndRevokedAtIsNullOrderByIdAsc(String orgId);

    List<OAuthGrant> findByOrgIdAndSubjectAndRevokedAtIsNullOrderByIdAsc(
            String orgId, String subject);

    Optional<OAuthGrant> findByIdAndOrgId(Long id, String orgId);

    @org.springframework.data.jpa.repository.Query(
            "select g from OAuthGrant g where g.revokedAt is null and"
                    + " coalesce(g.lastUsedAt, g.grantedAt) < :before")
    List<OAuthGrant> findUnusedSince(
            @org.springframework.data.repository.query.Param("before")
                    java.time.LocalDateTime before);

    @org.springframework.data.jpa.repository.Query(
            "select distinct g.orgId from OAuthGrant g where g.revokedAt is null and g.subject is"
                    + " not null")
    List<String> findOrgIdsWithMemberGrants();

    @org.springframework.data.jpa.repository.Query(
            "select distinct g.subject from OAuthGrant g where g.orgId = :orgId and g.revokedAt is"
                    + " null and g.subject is not null")
    List<String> findMembersWithGrants(
            @org.springframework.data.repository.query.Param("orgId") String orgId);
}
