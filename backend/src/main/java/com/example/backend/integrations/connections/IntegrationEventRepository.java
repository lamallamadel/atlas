package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface IntegrationEventRepository extends JpaRepository<IntegrationEvent, Long> {

    List<IntegrationEvent> findByConnectionIdOrderByIdAsc(Long connectionId);

    /** Purge du journal après 12 mois. */
    @Transactional
    @Modifying
    @Query("delete from IntegrationEvent e where e.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);

    /** Journal technique pour l'équipe Atlas (EX-INT-014), le plus récent d'abord. */
    @Query(
            "select e from IntegrationEvent e where (:provider is null or e.provider = :provider)"
                    + " and (:product is null or e.product = :product)"
                    + " and (:orgId is null or e.orgId = :orgId) order by e.id desc")
    org.springframework.data.domain.Page<IntegrationEvent> search(
            @Param("provider") IntegrationProvider provider,
            @Param("product") IntegrationProduct product,
            @Param("orgId") String orgId,
            org.springframework.data.domain.Pageable page);
}
