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
}
