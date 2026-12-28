package com.example.backend.agenda;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AgendaBlockRepository extends JpaRepository<AgendaBlock, Long> {

    Optional<AgendaBlock> findByIdAndOrgIdAndUserId(Long id, String orgId, String userId);

    @Query(
            "SELECT b FROM AgendaBlock b WHERE b.orgId = :org AND b.startTime < :to"
                    + " AND b.endTime > :from ORDER BY b.startTime")
    List<AgendaBlock> between(
            @Param("org") String org,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    @Query(
            "SELECT b FROM AgendaBlock b WHERE b.orgId = :org AND b.userId IN :users"
                    + " AND b.startTime < :to AND b.endTime > :from")
    List<AgendaBlock> busy(
            @Param("org") String org,
            @Param("users") Collection<String> users,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
