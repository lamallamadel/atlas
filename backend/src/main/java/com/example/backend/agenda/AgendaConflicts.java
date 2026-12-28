package com.example.backend.agenda;

import com.example.backend.util.DbTime;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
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
    public record Busy(
            Long appointmentId, String owner, LocalDateTime start, LocalDateTime end) {}

    static final String OWNER =
            "COALESCE(NULLIF(a.assigned_to, ''), NULLIF(d.assigned_to, ''), a.created_by)";

    private static final String LIVE =
            " FROM appointment a JOIN dossier d ON d.id = a.dossier_id WHERE a.org_id = ?"
                    + " AND a.status NOT IN ('CANCELLED', 'NO_SHOW') AND d.archived_at IS NULL"
                    + " AND a.start_time < ? AND a.end_time > ?";

    private final JdbcTemplate jdbc;
    private final EntityManager em;

    public AgendaConflicts(JdbcTemplate jdbc, EntityManager em) {
        this.jdbc = jdbc;
        this.em = em;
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
                        > 0;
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
