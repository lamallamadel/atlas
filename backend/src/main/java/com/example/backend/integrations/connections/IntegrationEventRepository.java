package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationEventRepository extends JpaRepository<IntegrationEvent, Long> {

    List<IntegrationEvent> findByConnectionIdOrderByIdAsc(Long connectionId);

    /** Purge du journal après 12 mois. */
    long deleteByCreatedAtBefore(LocalDateTime before);
}
