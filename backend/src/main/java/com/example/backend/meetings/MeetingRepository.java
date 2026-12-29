package com.example.backend.meetings;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** L'agence est nommée partout : les travaux de fond n'ont pas le filtre d'agence. */
public interface MeetingRepository extends JpaRepository<Meeting, Long> {

    Optional<Meeting> findByIdAndOrgId(Long id, String orgId);

    /** La même, réservée à celui qui la modifie jusqu'à la fin de la transaction. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Meeting m WHERE m.id = :id AND m.orgId = :org")
    Optional<Meeting> lock(@Param("id") Long id, @Param("org") String org);

    /** Réunion d'une salle, toutes agences : les messages de LiveKit ne disent pas laquelle. */
    record Room(Long id, String orgId, String roomKey, MeetingStatus status) {}

    @Query(
            "SELECT new com.example.backend.meetings.MeetingRepository$Room(m.id, m.orgId,"
                    + " m.roomKey, m.status) FROM Meeting m WHERE m.roomKey IN :keys")
    List<Room> rooms(@Param("keys") Collection<String> keys);

    @Query(
            "SELECT new com.example.backend.meetings.MeetingRepository$Room(m.id, m.orgId,"
                    + " m.roomKey, m.status) FROM Meeting m WHERE m.status ="
                    + " com.example.backend.meetings.MeetingStatus.LIVE ORDER BY m.id")
    List<Room> liveRooms();

    boolean existsByOrgIdAndJoinCode(String orgId, String joinCode);

    /** Réunion de ce code, seulement si ce membre y est invité. */
    @Query(
            "SELECT m.id FROM Meeting m, MeetingParticipant p WHERE p.meetingId = m.id"
                    + " AND m.orgId = :org AND m.joinCode = :code AND p.userId = :user")
    Optional<Long> joinable(
            @Param("org") String org, @Param("code") String code, @Param("user") String user);

    List<Meeting> findByOrgIdAndIdIn(String orgId, Collection<Long> ids);

    @Query("SELECT DISTINCT m.hostId FROM Meeting m WHERE m.orgId = :org")
    List<String> hosts(@Param("org") String org);

    /** À venir, celle en cours d'abord : {@code all}, ou celles de ces hôtes et ses invitations. */
    @Query(
            "SELECT m FROM Meeting m WHERE m.orgId = :org AND m.status IN :status"
                    + " AND (:all = TRUE OR m.hostId IN :hosts OR EXISTS (SELECT 1 FROM MeetingParticipant p"
                    + " WHERE p.meetingId = m.id AND p.userId = :user))"
                    + " ORDER BY CASE WHEN m.status ="
                    + " com.example.backend.meetings.MeetingStatus.LIVE THEN 0 ELSE 1 END,"
                    + " m.startTime, m.id")
    Page<Meeting> upcoming(
            @Param("org") String org,
            @Param("status") Collection<MeetingStatus> status,
            @Param("all") boolean all,
            @Param("hosts") Collection<String> hosts,
            @Param("user") String user,
            Pageable page);

    @Query(
            "SELECT m FROM Meeting m WHERE m.orgId = :org AND m.status IN :status"
                    + " AND (:all = TRUE OR m.hostId IN :hosts OR EXISTS (SELECT 1 FROM MeetingParticipant p"
                    + " WHERE p.meetingId = m.id AND p.userId = :user))"
                    + " ORDER BY m.startTime DESC, m.id DESC")
    Page<Meeting> past(
            @Param("org") String org,
            @Param("status") Collection<MeetingStatus> status,
            @Param("all") boolean all,
            @Param("hosts") Collection<String> hosts,
            @Param("user") String user,
            Pageable page);

    /** Vrai une seule fois : deux « Terminer » en même temps n'ont qu'un effet. */
    @Modifying(flushAutomatically = true)
    @Query(
            "UPDATE Meeting m SET m.status = com.example.backend.meetings.MeetingStatus.ENDED,"
                    + " m.endedAt = :now, m.updatedAt = :now WHERE m.id = :id AND m.orgId = :org"
                    + " AND m.status IN (com.example.backend.meetings.MeetingStatus.PLANNED,"
                    + " com.example.backend.meetings.MeetingStatus.LIVE)")
    int end(@Param("id") Long id, @Param("org") String org, @Param("now") LocalDateTime now);

    /** Toutes agences : à rappeler, ou prévues et déjà finies sans que personne soit entré. */
    @Query(
            "SELECT m FROM Meeting m WHERE m.status ="
                    + " com.example.backend.meetings.MeetingStatus.PLANNED AND (m.endTime <= :now"
                    + " OR (m.remindedAt IS NULL AND m.startTime <= :opening)) ORDER BY m.id")
    List<Meeting> due(@Param("now") LocalDateTime now, @Param("opening") LocalDateTime opening);
}
