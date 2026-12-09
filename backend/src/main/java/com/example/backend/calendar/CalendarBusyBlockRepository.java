package com.example.backend.calendar;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CalendarBusyBlockRepository extends JpaRepository<CalendarBusyBlock, Long> {

    @Modifying
    @Query("DELETE FROM CalendarBusyBlock b WHERE b.connectionId = :connectionId")
    void deleteByConnection(@Param("connectionId") Long connectionId);

    long countByConnectionId(Long connectionId);

    /**
     * Plages occupées des agents d'une agence (lecture avec l'agence explicite, portail compris).
     */
    @Query(
            "SELECT b FROM CalendarBusyBlock b WHERE b.orgId = :orgId AND b.userId IN :users"
                    + " AND b.endAt > :from AND b.startAt < :to")
    List<CalendarBusyBlock> findBusy(
            @Param("orgId") String orgId,
            @Param("users") Collection<String> users,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
