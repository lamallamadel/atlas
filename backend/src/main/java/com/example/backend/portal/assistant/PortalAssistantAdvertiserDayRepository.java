package com.example.backend.portal.assistant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortalAssistantAdvertiserDayRepository
        extends JpaRepository<PortalAssistantAdvertiserDayEntity, Long> {

    /** Somme d'un annonceur sur une période : annonces citées, visiteurs transmis, refus. */
    interface Sum {
        String getAdvertiser();

        long getCited();

        long getHandoffs();

        long getRefused();
    }

    boolean existsByAdvertiserAndDay(String advertiser, LocalDate day);

    @Modifying
    @Query(
            "update PortalAssistantAdvertiserDayEntity d set d.cited = d.cited + :n,"
                    + " d.updatedAt = :now where d.advertiser = :advertiser and d.day = :day")
    int cite(
            @Param("advertiser") String advertiser,
            @Param("day") LocalDate day,
            @Param("n") int n,
            @Param("now") LocalDateTime now);

    @Modifying
    @Query(
            "update PortalAssistantAdvertiserDayEntity d set d.handoffs = d.handoffs + 1,"
                    + " d.updatedAt = :now where d.advertiser = :advertiser and d.day = :day")
    int handoffOne(
            @Param("advertiser") String advertiser,
            @Param("day") LocalDate day,
            @Param("now") LocalDateTime now);

    @Modifying
    @Query(
            "update PortalAssistantAdvertiserDayEntity d set d.refused = d.refused + 1,"
                    + " d.updatedAt = :now where d.advertiser = :advertiser and d.day = :day")
    int refuseOne(
            @Param("advertiser") String advertiser,
            @Param("day") LocalDate day,
            @Param("now") LocalDateTime now);

    @Query(
            "select d.advertiser as advertiser, coalesce(sum(d.cited), 0) as cited,"
                    + " coalesce(sum(d.handoffs), 0) as handoffs,"
                    + " coalesce(sum(d.refused), 0) as refused"
                    + " from PortalAssistantAdvertiserDayEntity d"
                    + " where d.day >= :from and d.day <= :to group by d.advertiser")
    List<Sum> sums(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
