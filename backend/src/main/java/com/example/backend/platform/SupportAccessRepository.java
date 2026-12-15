package com.example.backend.platform;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SupportAccessRepository extends JpaRepository<SupportAccessEntity, Long> {

    @Query(
            "select a from SupportAccessEntity a where a.actorId = :actor and a.closedAt is null"
                    + " and a.expiresAt > :now order by a.id desc")
    List<SupportAccessEntity> open(@Param("actor") String actor, @Param("now") LocalDateTime now);
}
