package com.example.backend.assistant;

import com.example.backend.util.DbTime;
import com.example.backend.deals.DossierIdentity;
import com.example.backend.security.DossierArchive;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Pages des tâches programmées, écrites sans modèle à partir des données : rien d'inventé, rien qui
 * dépende d'un moteur allumé, aucun message compté. Chaque lecture porte l'agence et la personne :
 * la tâche de fond n'a pas de filtre d'agence. Pas de téléphone ni d'e-mail de client : la page
 * part aussi par e-mail.
 */
@Component
public class AssistantDigests {

    private static final String CLIENT = DossierIdentity.of(DossierIdentity.NAME, "d");

    /** Une page prête à envoyer ; {@code text} au format des réponses (gras, listes, liens). */
    public record Digest(String title, String text, boolean empty) {}

    static final int FOLLOW_UP_DAYS = 3;
    private static final String OPEN = "('NEW','QUALIFYING','QUALIFIED','APPOINTMENT')";
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH);
    private static final DateTimeFormatter HOUR =
            DateTimeFormatter.ofPattern("HH'h'mm", Locale.FRENCH);
    private static final DateTimeFormatter SHORT =
            DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH);

    private final JdbcTemplate jdbc;

    public AssistantDigests(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ brief du matin

    public Digest brief(String orgId, String userId, LocalDate day) {
        List<String> parts = new ArrayList<>();
        List<String> visits = appointmentsOf(orgId, userId, day);
        List<String> late = followUps(orgId, userId, day.atTime(8, 0), 5);
        List<String> fresh = newDossiers(orgId, userId, 5);
        List<String> tasks = overdueTasks(orgId, userId, day.atStartOfDay(), 5);
        section(parts, "Rendez-vous aujourd’hui", visits);
        section(parts, "À relancer", late);
        section(parts, "Nouveaux dossiers", fresh);
        section(parts, "Tâches en retard", tasks);
        boolean empty = parts.isEmpty();
        if (empty) {
            parts.add(
                    "Journée calme : ni rendez-vous, ni relance en retard, ni nouveau dossier, ni"
                            + " tâche en retard.");
        }
        return new Digest("Brief du " + day.format(DAY), String.join("\n\n", parts), empty);
    }

    // ------------------------------------------------------------------ relances

    public Digest followUps(String orgId, String userId, LocalDateTime now) {
        List<String> late = followUps(orgId, userId, now, 10);
        if (late.isEmpty()) {
            return new Digest(
                    "Relances du " + now.toLocalDate().format(DAY),
                    "Aucun client sans nouvelles depuis plus de " + FOLLOW_UP_DAYS + " jours.",
                    true);
        }
        return new Digest(
                "Relances du " + now.toLocalDate().format(DAY),
                "**Sans nouvelles depuis plus de "
                        + FOLLOW_UP_DAYS
                        + " jours**\n"
                        + String.join("\n", late)
                        + "\n\nDemandez à Atlas IA de préparer un message pour chacun.",
                false);
    }

    // ------------------------------------------------------------------ visite

    /** Rendez-vous de la personne qui commencent entre {@code from} et {@code to}. */
    public List<Long> appointmentsStarting(
            String orgId, String userId, LocalDateTime from, LocalDateTime to) {
        return jdbc.queryForList(
                "SELECT id FROM appointment WHERE org_id = ? AND assigned_to = ? AND start_time >="
                        + " ? AND start_time < ? AND status IN ('SCHEDULED','CONFIRMED') ORDER BY"
                        + " start_time",
                Long.class,
                orgId,
                userId,
                DbTime.toDb(from),
                DbTime.toDb(to));
    }

    public Optional<Digest> visit(String orgId, String userId, long appointmentId) {
        List<Map<String, Object>> rows =
                jdbc.queryForList(
                        "SELECT a.start_time, a.location, a.notes AS anotes, d.id AS did,"
                                + " "
                                + CLIENT
                                + " AS lead_name, d.status, d.notes AS dnotes, n.id AS nid,"
                                + " n.title, n.city FROM appointment a LEFT JOIN dossier d ON d.id"
                                + " = a.dossier_id AND d.org_id = a.org_id LEFT JOIN annonce n ON"
                                + " n.id = d.annonce_id AND n.org_id = a.org_id WHERE a.id = ? AND"
                                + " a.org_id = ? AND a.assigned_to = ?",
                        appointmentId,
                        orgId,
                        userId);
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> r = rows.get(0);
        LocalDateTime start = DbTime.fromDb(r.get("start_time"));
        String client = text(r.get("lead_name"), "le client");
        List<String> parts = new ArrayList<>();
        StringBuilder head = new StringBuilder();
        head.append("**")
                .append(start.format(DAY))
                .append(" à ")
                .append(start.format(HOUR))
                .append("**");
        if (r.get("location") != null) {
            head.append(", ").append(r.get("location"));
        }
        parts.add(head.toString());
        List<String> who = new ArrayList<>();
        if (r.get("did") != null) {
            who.add(
                    "- Client : ["
                            + client
                            + "](/pro/dossiers/"
                            + r.get("did")
                            + ") ("
                            + statusLabel(r.get("status"))
                            + ")");
        }
        if (r.get("nid") != null) {
            who.add(
                    "- Bien : ["
                            + text(r.get("title"), "annonce " + r.get("nid"))
                            + "](/pro/annonces/"
                            + r.get("nid")
                            + ")"
                            + (r.get("city") != null ? ", " + r.get("city") : ""));
        }
        if (r.get("anotes") != null && !r.get("anotes").toString().isBlank()) {
            who.add("- Objet : " + cut(r.get("anotes").toString(), 200));
        }
        if (!who.isEmpty()) {
            parts.add(String.join("\n", who));
        }
        if (r.get("did") != null) {
            List<String> history =
                    jdbc
                            .queryForList(
                                    "SELECT created_at, content FROM activity WHERE dossier_id = ?"
                                            + " AND org_id = ? ORDER BY created_at DESC",
                                    ((Number) r.get("did")).longValue(),
                                    orgId)
                            .stream()
                            .limit(3)
                            .map(
                                    a ->
                                            "- "
                                                    + DbTime.fromDb(a.get("created_at"))
                                                            .format(SHORT)
                                                    + " : "
                                                    + cut(text(a.get("content"), ""), 160))
                            .toList();
            section(parts, "Derniers échanges", history);
            if (r.get("dnotes") != null && !r.get("dnotes").toString().isBlank()) {
                parts.add("**Notes du dossier**\n" + cut(r.get("dnotes").toString(), 400));
            }
        }
        return Optional.of(
                new Digest(
                        "Visite avec " + client + " à " + start.format(HOUR),
                        String.join("\n\n", parts),
                        false));
    }

    // ------------------------------------------------------------------ semaine

    public Digest week(String orgId, LocalDate monday) {
        LocalDateTime from = monday.minusWeeks(1).atStartOfDay();
        LocalDateTime to = monday.atStartOfDay();
        LocalDateTime before = from.minusWeeks(1);
        String rows =
                line(
                                "Dossiers reçus",
                                countDossiers(orgId, from, to),
                                countDossiers(orgId, before, from))
                        + "\n"
                        + line(
                                "Dossiers gagnés",
                                countOutcomes(orgId, "WON", from, to),
                                countOutcomes(orgId, "WON", before, from))
                        + "\n"
                        + line(
                                "Dossiers perdus",
                                countOutcomes(orgId, "LOST", from, to),
                                countOutcomes(orgId, "LOST", before, from))
                        + "\n"
                        + line(
                                "Rendez-vous faits",
                                countAppointments(orgId, from, to),
                                countAppointments(orgId, before, from));
        return new Digest(
                "Semaine du " + monday.minusWeeks(1).format(DAY),
                "**Du "
                        + from.toLocalDate().format(SHORT)
                        + " au "
                        + to.toLocalDate().minusDays(1).format(SHORT)
                        + ", comparé à la semaine d’avant**\n"
                        + rows
                        + "\n\nLe détail est dans [Rapports](/pro/reports).",
                false);
    }

    static LocalDate mondayOf(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    // ------------------------------------------------------------------ lectures

    private List<String> appointmentsOf(String orgId, String userId, LocalDate day) {
        return jdbc
                .queryForList(
                        "SELECT a.start_time, a.location, d.id AS did, "
                                + CLIENT
                                + " AS lead_name FROM appointment a LEFT JOIN dossier d ON d.id ="
                                + " a.dossier_id AND d.org_id = a.org_id WHERE d.archived_at IS"
                                + " NULL AND a.org_id = ? AND a.assigned_to = ? AND a.start_time >="
                                + " ? AND a.start_time < ? AND a.status NOT IN ('CANCELLED',"
                                + " 'NO_SHOW') ORDER BY"
                                + " a.start_time",
                        orgId,
                        userId,
                        DbTime.toDb(day.atStartOfDay()),
                        DbTime.toDb(day.plusDays(1).atStartOfDay()))
                .stream()
                .map(
                        r ->
                                "- "
                                        + DbTime.fromDb(r.get("start_time")).format(HOUR)
                                        + (r.get("did") != null
                                                ? " avec " + link(r.get("lead_name"), r.get("did"))
                                                : "")
                                        + (r.get("location") != null
                                                ? ", " + r.get("location")
                                                : ""))
                .toList();
    }

    private List<String> followUps(String orgId, String userId, LocalDateTime now, int limit) {
        LocalDateTime before = now.minusDays(FOLLOW_UP_DAYS);
        return jdbc
                .queryForList(
                        "SELECT d.id, "
                                + CLIENT
                                + " AS lead_name, COALESCE((SELECT MAX(a.created_at) FROM activity"
                                + " a WHERE a.dossier_id = d.id), d.created_at) AS last_at FROM"
                                + " dossier d WHERE d.archived_at IS NULL AND d.org_id = ? AND"
                                + " d.assigned_to = ? AND d.status IN "
                                + OPEN
                                + " AND COALESCE((SELECT MAX(a.created_at) FROM activity a WHERE"
                                + " a.dossier_id = d.id), d.created_at) < ? ORDER BY last_at",
                        orgId,
                        userId,
                        DbTime.toDb(before))
                .stream()
                .limit(limit)
                .map(
                        r -> {
                            LocalDateTime last = DbTime.fromDb(r.get("last_at"));
                            long days =
                                    ChronoUnit.DAYS.between(last.toLocalDate(), now.toLocalDate());
                            return "- "
                                    + link(r.get("lead_name"), r.get("id"))
                                    + " : "
                                    + days
                                    + " jours";
                        })
                .toList();
    }

    private List<String> newDossiers(String orgId, String userId, int limit) {
        return jdbc
                .queryForList(
                        "SELECT id, "
                                + CLIENT
                                + " AS lead_name, created_at FROM dossier d WHERE archived_at IS"
                                + " NULL AND org_id = ? AND status = 'NEW' AND (assigned_to = ? OR"
                                + " assigned_to IS NULL) ORDER BY created_at DESC",
                        orgId,
                        userId)
                .stream()
                .limit(limit)
                .map(
                        r ->
                                "- "
                                        + link(r.get("lead_name"), r.get("id"))
                                        + ", reçu le "
                                        + DbTime.fromDb(r.get("created_at")).format(SHORT))
                .toList();
    }

    private List<String> overdueTasks(String orgId, String userId, LocalDateTime now, int limit) {
        return jdbc
                .queryForList(
                        "SELECT title, due_date, dossier_id FROM task WHERE "
                                + DossierArchive.CHILD
                                + " AND org_id = ? AND"
                                + " assigned_to = ? AND status IN ('TODO','IN_PROGRESS') AND"
                                + " due_date < ? ORDER BY due_date",
                        orgId,
                        userId,
                        DbTime.toDb(now))
                .stream()
                .limit(limit)
                .map(
                        r ->
                                "- "
                                        + text(r.get("title"), "Tâche")
                                        + " (prévue le "
                                        + DbTime.fromDb(r.get("due_date")).format(SHORT)
                                        + ")")
                .toList();
    }

    private long countDossiers(String orgId, LocalDateTime from, LocalDateTime to) {
        return count(
                "SELECT COUNT(*) FROM dossier WHERE archived_at IS NULL AND org_id = ? AND"
                        + " created_at >= ? AND created_at < ?",
                orgId,
                from,
                to);
    }

    private long countOutcomes(String orgId, String outcome, LocalDateTime from, LocalDateTime to) {
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM dossier_outcome WHERE "
                                + DossierArchive.CHILD
                                + " AND org_id = ? AND outcome = ? AND"
                                + " closed_at >= ? AND closed_at < ?",
                        Long.class,
                        orgId,
                        outcome,
                        DbTime.toDb(from),
                        DbTime.toDb(to));
        return n == null ? 0 : n;
    }

    private long countAppointments(String orgId, LocalDateTime from, LocalDateTime to) {
        return count(
                "SELECT COUNT(*) FROM appointment WHERE "
                        + DossierArchive.CHILD
                        + " AND org_id = ? AND status = 'COMPLETED' AND"
                        + " start_time >= ? AND start_time < ?",
                orgId,
                from,
                to);
    }

    private long count(String sql, String orgId, LocalDateTime from, LocalDateTime to) {
        Long n = jdbc.queryForObject(sql, Long.class, orgId, DbTime.toDb(from), DbTime.toDb(to));
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------------ mise en forme

    private static String line(String label, long now, long before) {
        return "- " + label + " : **" + now + "** (semaine d’avant : " + before + ")";
    }

    private static void section(List<String> parts, String title, List<String> lines) {
        if (!lines.isEmpty()) {
            parts.add("**" + title + "**\n" + String.join("\n", lines));
        }
    }

    private static String link(Object name, Object id) {
        return "["
                + text(name, "Dossier " + id).replace("[", "(").replace("]", ")")
                + "](/pro/dossiers/"
                + id
                + ")";
    }

    private static String text(Object v, String fallback) {
        return v == null || v.toString().isBlank()
                ? fallback
                : v.toString().replaceAll("\\s+", " ").trim();
    }

    private static String cut(String s, int max) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    private static String statusLabel(Object status) {
        return switch (String.valueOf(status)) {
            case "NEW" -> "nouveau";
            case "QUALIFYING" -> "en qualification";
            case "QUALIFIED" -> "qualifié";
            case "APPOINTMENT" -> "rendez-vous";
            case "WON" -> "gagné";
            case "LOST" -> "perdu";
            default -> "en cours";
        };
    }
}
