package com.example.backend.meetings;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingParticipantRepository extends JpaRepository<MeetingParticipant, Long> {

    /** Réunions à venir ou en cours que ce membre n'a pas déclinées. */
    @Query(
            "SELECT m FROM Meeting m, MeetingParticipant p WHERE p.meetingId = m.id"
                    + " AND m.orgId = :org AND p.orgId = :org AND p.userId = :user"
                    + " AND p.reply <> com.example.backend.meetings.MeetingReply.DECLINED"
                    + " AND m.status IN (com.example.backend.meetings.MeetingStatus.PLANNED,"
                    + " com.example.backend.meetings.MeetingStatus.LIVE)"
                    + " AND m.startTime < :to AND m.endTime > :from ORDER BY m.startTime")
    List<Meeting> expected(
            @Param("org") String org,
            @Param("user") String user,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}
