package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationOAuthStateRepository
        extends JpaRepository<IntegrationOAuthState, Long> {

    Optional<IntegrationOAuthState> findByStateHash(String stateHash);

    long deleteByExpiresAtBefore(LocalDateTime before);
}
