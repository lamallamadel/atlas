package com.example.backend.agenda;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.util.DbTime;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Créneaux déjà pris. En SQL avec l'agence en clair : « mes dossiers » cacherait à un agent les
 * rendez-vous qui bloquent pourtant le créneau.
 */
@Component
public class AgendaConflicts {

    /** Occupation d'un membre ; {@code appointmentId} est nul pour un créneau personnel. */
    public record Busy(Long appointmentId, String owner, LocalDateTime start, LocalDateTime end) {}

    /** Réunion à laquelle un membre est attendu, ou jours d'absence ({@code meetingId} nul). */
    public record TeamTime(Long meetingId, String member, LocalDateTime start, LocalDateTime end) {}

    static final String OWNER =
            "COALESCE(NULLIF(a.assigned_to, ''), NULLIF(d.assigned_to, ''), a.created_by)";

    private static final String LIVE =
            " FROM appointment a JOIN dossier d ON d.id = a.dossier_id WHERE a.org_id = ?"
                    + " AND a.status NOT IN ('CANCELLED', 'NO_SHOW') AND d.archived_at IS NULL"
                    + " AND a.start_time < ? AND a.end_time > ?";

    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final EntitlementService entitlements;

    public AgendaConflicts(JdbcTemplate jdbc, EntityManager em, EntitlementService entitlements) {
        this.jdbc = jdbc;
        this.em = em;
        this.entitlements = entitlements;
    }

    /** Deux enregistrements simultanés de la même agence passent l'un après l'autre. */
    public void lock(String org) {
        jdbc.query("SELECT id FROM organization WHERE org_id = ? FOR UPDATE", rs -> {}, org);
    }

    /** Rendez-vous non annulés de toute l'agence sur la période. */
    public List<Busy> appointments(String org, LocalDateTime from, LocalDateTime to) {
        em.flush();
        return jdbc.query(
                "SELECT a.id, " + OWNER + " AS owner_id, a.start_time, a.end_time" + LIVE,
                (rs, i) ->
                        new Busy(
                                rs.getLong("id"),
                                rs.getString("owner_id"),
                                DbTime.fromDb(rs.getObject("start_time")),
                                DbTime.fromDb(rs.getObject("end_time"))),
                org,
                DbTime.toDb(to),
                DbTime.toDb(from));
    }

    /**
     * Réunions prévues ou en cours, une ligne par membre qui n'a pas décliné, et absences. Module
     * coupé : rien, car personne ne verrait ce qui prend le créneau.
     */
    public List<TeamTime> teamTime(String org, LocalDateTime from, LocalDateTime to) {
        if (!entitlements.isEnabled(org, Feature.MODULE_MEETING)) {
            return List.of();
        }
        em.flush();
        List<TeamTime> out =
                new ArrayList<>(
                        jdbc.query(
                                "SELECT m.id, p.user_id, m.start_time, m.end_time FROM meeting m"
                                        + " JOIN meeting_participant p ON p.meeting_id = m.id"
                                        + " WHERE m.org_id = ? AND m.status IN ('PLANNED', 'LIVE')"
                                        + " AND p.reply <> 'DECLINED'"
                                        + " AND m.start_time < ? AND m.end_time > ?"
                                        + " ORDER BY m.start_time, p.id",
                                (rs, i) ->
                                        new TeamTime(
                                                rs.getLong("id"),
                                                rs.getString("user_id"),
                                                DbTime.fromDb(rs.getObject("start_time")),
                                                DbTime.fromDb(rs.getObject("end_time"))),
                                org,
                                DbTime.toDb(to),
                                DbTime.toDb(from)));
        out.addAll(
                jdbc.query(
                        "SELECT user_id, start_date, end_date FROM member_absence WHERE org_id = ?"
                                + " AND start_date <= ? AND end_date >= ? ORDER BY start_date, id",
                        (rs, i) ->
                                new TeamTime(
                                        null,
                                        rs.getString("user_id"),
                                        rs.getObject("start_date", LocalDate.class).atStartOfDay(),
                                        rs.getObject("end_date", LocalDate.class)
                                                .plusDays(1)
                                                .atStartOfDay()),
                        org,
                        to.minusNanos(1).toLocalDate(),
                        from.toLocalDate()));
        return out;
    }

    /**
     * Membres pris sur ce créneau, absences à part ; {@code exceptMeeting} : celle qu'on modifie.
     */
    public Set<String> busyMembers(
            String org, LocalDateTime start, LocalDateTime end, Long exceptMeeting) {
        Set<String> out = new HashSet<>();
        appointments(org, start, end).forEach(b -> out.add(b.owner()));
        out.addAll(
                jdbc.queryForList(
                        "SELECT user_id FROM agenda_block WHERE org_id = ? AND start_time < ?"
                                + " AND end_time > ?",
                        String.class,
                        org,
                        DbTime.toDb(end),
                        DbTime.toDb(start)));
        teamTime(org, start, end).stream()
                .filter(t -> t.meetingId() != null && !t.meetingId().equals(exceptMeeting))
                .forEach(t -> out.add(t.member()));
        return out;
    }

    /** Tous ceux à qui appartient un rendez-vous de l'agence. */
    public List<String> owners(String org) {
        em.flush();
        return jdbc.queryForList(
                "SELECT DISTINCT "
                        + OWNER
                        + " FROM appointment a JOIN dossier d ON d.id = a.dossier_id WHERE"
                        + " a.org_id = ? AND "
                        + OWNER
                        + " IS NOT NULL",
                String.class,
                org);
    }

    public boolean memberBusy(
            String org,
            String member,
            LocalDateTime start,
            LocalDateTime end,
            Long exceptAppointment,
            Long exceptBlock) {
        em.flush();
        return count(
                                "SELECT COUNT(*)" + LIVE + " AND " + OWNER + " = ? AND a.id <> ?",
                                org,
                                DbTime.toDb(end),
                                DbTime.toDb(start),
                                member,
                                orNone(exceptAppointment))
                        > 0
                || count(
                                "SELECT COUNT(*) FROM agenda_block WHERE org_id = ?"
                                        + " AND start_time < ? AND end_time > ? AND user_id = ?"
                                        + " AND id <> ?",
                                org,
                                DbTime.toDb(end),
                                DbTime.toDb(start),
                                member,
                                orNone(exceptBlock))
                        > 0
                || teamTime(org, start, end).stream().anyMatch(t -> member.equals(t.member()));
    }

    public void requireMemberFree(
            String org,
            String member,
            LocalDateTime start,
            LocalDateTime end,
            Long exceptAppointment,
            Long exceptBlock) {
        if (member != null && memberBusy(org, member, start, end, exceptAppointment, exceptBlock)) {
            throw AgendaRules.refused(
                    HttpStatus.CONFLICT,
                    "AGENDA_CONFLICT: ce créneau est déjà pris dans l'agenda. Choisissez une autre"
                            + " heure.");
        }
    }

    /** Le même client : ce dossier, ou un autre dossier de la même personne. */
    public void requireClientFree(
            String org,
            Long dossierId,
            LocalDateTime start,
            LocalDateTime end,
            Long exceptAppointment) {
        em.flush();
        if (count(
                        "SELECT COUNT(*)"
                                + LIVE
                                + " AND (d.id = ? OR d.contact_id = (SELECT x.contact_id FROM"
                                + " dossier x WHERE x.id = ?)) AND a.id <> ?",
                        org,
                        DbTime.toDb(end),
                        DbTime.toDb(start),
                        dossierId,
                        dossierId,
                        orNone(exceptAppointment))
                > 0) {
            throw AgendaRules.refused(
                    HttpStatus.CONFLICT,
                    "AGENDA_CONFLICT: ce client a déjà un rendez-vous à cette heure.");
        }
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private static Long orNone(Long id) {
        return id == null ? -1L : id;
    }
}
