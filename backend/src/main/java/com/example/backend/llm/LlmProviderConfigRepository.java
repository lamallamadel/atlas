package com.example.backend.llm;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LlmProviderConfigRepository extends JpaRepository<LlmProviderConfig, Long> {

    Optional<LlmProviderConfig> findByOrgId(String orgId);

    /** Réserve l'alerte du jour : 1 pour un seul appelant, 0 si elle est déjà partie. */
    @Modifying
    @Query(
            "update LlmProviderConfig c set c.alertedAt = :now where c.orgId = :orgId"
                    + " and (c.alertedAt is null or c.alertedAt < :before)")
    int markAlerted(
            @Param("orgId") String orgId,
            @Param("now") LocalDateTime now,
            @Param("before") LocalDateTime before);
}
