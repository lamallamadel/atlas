package com.example.backend.publicapi;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ApiIdempotencyRepository extends JpaRepository<ApiIdempotency, Long> {

    Optional<ApiIdempotency> findByOrgIdAndIdempotencyKey(String orgId, String idempotencyKey);

    @Modifying
    @Query("DELETE FROM ApiIdempotency i WHERE i.expiresAt <= :now")
    int deleteExpired(@Param("now") LocalDateTime now);
}
