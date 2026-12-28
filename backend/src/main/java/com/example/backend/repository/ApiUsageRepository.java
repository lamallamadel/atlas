package com.example.backend.repository;

import com.example.backend.entity.ApiUsageEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface ApiUsageRepository extends JpaRepository<ApiUsageEntity, Long> {

    /** Appels d'un jeton d'agence (sans membre) ; ceux d'avant V257 n'avaient pas de membre. */
    Optional<ApiUsageEntity> findByOauthAppIdAndSubjectIsNullAndUsageDateAndEndpoint(
            Long oauthAppId, java.time.LocalDate usageDate, String endpoint);

    /** Appels d'un jeton de membre (SF-28, EX-OAU-020). */
    Optional<ApiUsageEntity> findByOauthAppIdAndSubjectAndUsageDateAndEndpoint(
            Long oauthAppId, String subject, java.time.LocalDate usageDate, String endpoint);

    /** Appels par application et par membre depuis une date : [appId, subject, total]. */
    @Query(
            "SELECT u.oauthAppId, u.subject, SUM(u.requestCount) FROM ApiUsageEntity u WHERE"
                    + " u.orgId = :orgId AND u.oauthAppId IS NOT NULL AND u.usageDate >= :since"
                    + " GROUP BY u.oauthAppId, u.subject")
    List<Object[]> sumAppRequestsSince(String orgId, LocalDate since);

    Optional<ApiUsageEntity> findByApiKeyIdAndUsageDateAndEndpoint(
            Long apiKeyId, LocalDate usageDate, String endpoint);

    List<ApiUsageEntity> findByApiKeyIdAndUsageDateBetween(
            Long apiKeyId, LocalDate startDate, LocalDate endDate);

    @Query(
            "SELECT u FROM ApiUsageEntity u WHERE u.orgId = :orgId AND u.usageDate BETWEEN :startDate AND :endDate")
    List<ApiUsageEntity> findByOrgIdAndDateRange(
            String orgId, LocalDate startDate, LocalDate endDate);

    @Query(
            "SELECT SUM(u.requestCount) FROM ApiUsageEntity u WHERE u.apiKeyId = :apiKeyId AND u.usageDate = :date")
    Long sumRequestCountByApiKeyIdAndDate(Long apiKeyId, LocalDate date);
}
