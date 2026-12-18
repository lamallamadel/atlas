package com.example.backend.integrations.connections;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IntegrationOAuthStateRepository
        extends JpaRepository<IntegrationOAuthState, Long> {

    Optional<IntegrationOAuthState> findByStateHash(String stateHash);

    @Modifying
    @Query("delete from IntegrationOAuthState s where s.expiresAt < :before")
    int deleteExpired(@Param("before") LocalDateTime before);
}
