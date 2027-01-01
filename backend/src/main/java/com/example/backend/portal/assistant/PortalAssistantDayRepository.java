package com.example.backend.portal.assistant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortalAssistantDayRepository
        extends JpaRepository<PortalAssistantDayEntity, Long> {

    boolean existsByOrgIdAndDay(String orgId, LocalDate day);

    /** Fenêtres ouvertes ce jour-là ; null si aucune ligne. */
    @Query(
            "select d.conversations from PortalAssistantDayEntity d"
                    + " where d.orgId = :orgId and d.day = :day")
    Integer conversations(@Param("orgId") String orgId, @Param("day") LocalDate day);

    /**
     * Compte une fenêtre tant que le plafond n'est pas atteint : une seule requête, la base tranche
     * entre deux ouvertures simultanées. Rend 1 si la fenêtre est comptée, 0 sinon.
     */
    @Modifying
    @Query(
            "update PortalAssistantDayEntity d set d.conversations = d.conversations + 1,"
                    + " d.updatedAt = :now"
                    + " where d.orgId = :orgId and d.day = :day and d.conversations < :cap")
    int openOne(
            @Param("orgId") String orgId,
            @Param("day") LocalDate day,
            @Param("cap") int cap,
            @Param("now") LocalDateTime now);

    @Modifying
    @Query(
            "update PortalAssistantDayEntity d set d.handoffs = d.handoffs + 1, d.updatedAt = :now"
                    + " where d.orgId = :orgId and d.day = :day")
    int handoffOne(
            @Param("orgId") String orgId,
            @Param("day") LocalDate day,
            @Param("now") LocalDateTime now);

    @Query(
            "select coalesce(sum(d.conversations), 0) from PortalAssistantDayEntity d"
                    + " where d.orgId = :orgId and d.day >= :from and d.day <= :to")
    long conversationsBetween(
            @Param("orgId") String orgId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query(
            "select coalesce(sum(d.handoffs), 0) from PortalAssistantDayEntity d"
                    + " where d.orgId = :orgId and d.day >= :from and d.day <= :to")
    long handoffsBetween(
            @Param("orgId") String orgId, @Param("from") LocalDate from, @Param("to") LocalDate to);
}
