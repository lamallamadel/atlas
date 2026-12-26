package com.example.backend.service;

import com.example.backend.dto.AgentPerformanceResponse.AgentMetrics;
import com.example.backend.dto.KpiReportResponse;
import com.example.backend.entity.enums.ReportFrequency;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Contenu d'un rapport envoyé par e-mail : mêmes tableaux, libellés et règles que la page Rapports
 * ({@code frontend/src/app/utils/report-view.ts}). « — » quand il n'y a rien à mesurer, pas de taux
 * sous 5 dossiers, aucun nom ni coordonnée de client.
 */
final class ScheduledReportContent {

    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String NB = "\u00a0";
    private static final String NONE = "—";
    private static final int MIN_SAMPLE = 5;

    private static final Map<String, String> STAGES =
            Map.of(
                    "NEW", "Nouveau",
                    "QUALIFYING", "En qualification",
                    "QUALIFIED", "Qualifié",
                    "APPOINTMENT", "RDV",
                    "WON", "Gagné",
                    "LOST", "Perdu");

    private static final Map<String, String> SOURCES =
            Map.of(
                    "PORTAIL", "Portail Atlas",
                    "VITRINE", "Site vitrine Atlas",
                    "BOURSE_MANDATS", "Bourse aux mandats",
                    "API", "API publique",
                    "UNKNOWN", "Non renseignée");

    /** Jours couverts, bornes comprises. */
    record Period(LocalDate from, LocalDate to) {

        /** Semaine (lundi à dimanche) ou mois civil terminé avant {@code day}. */
        static Period before(ReportFrequency frequency, LocalDate day) {
            if (frequency == ReportFrequency.MONTHLY) {
                LocalDate first = day.withDayOfMonth(1).minusMonths(1);
                return new Period(first, first.with(TemporalAdjusters.lastDayOfMonth()));
            }
            LocalDate monday =
                    day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
            return new Period(monday, monday.plusDays(6));
        }

        String label() {
            return "du " + FR.format(from) + " au " + FR.format(to);
        }

        String fileName() {
            return "rapport-" + from + "-au-" + to + ".csv";
        }
    }

    private record Section(String title, List<String> head, List<List<String>> rows) {}

    private final Period period;
    private final List<Section> sections;

    @SuppressWarnings("unchecked")
    ScheduledReportContent(Period period, KpiReportResponse kpi, Map<String, Object> analytics) {
        this.period = period;
        List<Map<String, Object>> stages =
                (List<Map<String, Object>>) analytics.get("conversionFunnel");
        List<AgentMetrics> agents = (List<AgentMetrics>) analytics.get("agentPerformance");
        List<Map<String, Object>> sources =
                (List<Map<String, Object>>) analytics.get("leadSources");
        long received = stages.stream().mapToLong(s -> number(s, "count")).sum();
        long won =
                stages.stream()
                        .filter(s -> "WON".equals(s.get("stage")))
                        .mapToLong(s -> number(s, "count"))
                        .sum();
        this.sections =
                List.of(
                        new Section(
                                "Chiffres clés",
                                List.of("Indicateur", "Valeur"),
                                List.of(
                                        List.of("Dossiers reçus", "" + received),
                                        List.of("Dossiers gagnés", "" + won),
                                        List.of("Taux de gain", rate(won, received)),
                                        List.of(
                                                "Première réponse",
                                                delay(kpi.getAverageResponseTimeHours())),
                                        List.of(
                                                "Rendez-vous honorés",
                                                percent(kpi.getAppointmentShowRate())),
                                        List.of(
                                                "Délai moyen d’un gain",
                                                days(kpi.getPipelineVelocityDays())))),
                        new Section(
                                "Dossiers par étape",
                                List.of("Étape", "Dossiers", "Part"),
                                stages.stream()
                                        .map(
                                                s ->
                                                        List.of(
                                                                label(STAGES, s.get("stage")),
                                                                "" + number(s, "count"),
                                                                percent(share(s))))
                                        .toList()),
                        new Section(
                                "Dossiers par agent",
                                List.of(
                                        "Agent",
                                        "Dossiers",
                                        "Gagnés",
                                        "Taux de gain",
                                        "Première réponse"),
                                agents.stream()
                                        .map(
                                                a ->
                                                        List.of(
                                                                agent(a),
                                                                "" + a.getDossiersAssigned(),
                                                                "" + a.getDossiersWon(),
                                                                rate(
                                                                        a.getDossiersWon(),
                                                                        a.getDossiersAssigned()),
                                                                delay(
                                                                        a
                                                                                .getAverageResponseTimeHours())))
                                        .toList()),
                        new Section(
                                "Origine des dossiers",
                                List.of("Origine", "Dossiers", "Part", "Taux de gain"),
                                sources.stream()
                                        .map(
                                                s ->
                                                        List.of(
                                                                label(SOURCES, s.get("source")),
                                                                "" + number(s, "count"),
                                                                percent(share(s)),
                                                                rate(
                                                                        number(s, "won"),
                                                                        number(s, "count"))))
                                        .toList()));
    }

    /** Texte de l'e-mail : les chiffres clés ; le détail est dans le fichier. */
    String text(String reportName) {
        String figures =
                sections.get(0).rows().stream()
                        .map(r -> r.get(0) + " : " + r.get(1))
                        .collect(Collectors.joining("\n"));
        return "Bonjour,\n\nVoici le rapport « "
                + reportName
                + " », "
                + period.label()
                + ".\n\n"
                + figures
                + "\n\nLe détail par étape, par agent et par origine est dans le fichier joint."
                + " « — » : rien à mesurer, ou moins de 5 dossiers pour un taux."
                + "\n\nCet envoi se règle dans Atlas, page Rapports.";
    }

    /** Point-virgule et marque UTF-8 : Excel en français ouvre le fichier avec ses accents. */
    byte[] csv() {
        List<String> lines = new ArrayList<>();
        lines.add(line(List.of("Rapport", period.label())));
        lines.add("");
        for (Section s : sections) {
            lines.add(line(List.of(s.title())));
            lines.add(line(s.head()));
            s.rows().forEach(r -> lines.add(line(r)));
            lines.add("");
        }
        return ("\uFEFF" + String.join("\r\n", lines)).getBytes(StandardCharsets.UTF_8);
    }

    private static String line(List<String> cells) {
        return cells.stream().map(ScheduledReportContent::cell).collect(Collectors.joining(";"));
    }

    /** Une origine est un texte saisi : elle ne doit pas devenir une formule du tableur. */
    static String cell(String value) {
        String v = value;
        if (!v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0) {
            v = "'" + v;
        }
        return v.matches("(?s).*[;\"\r\n].*") ? '"' + v.replace("\"", "\"\"") + '"' : v;
    }

    private static String agent(AgentMetrics a) {
        if (a.getAgentName() != null) {
            return a.getAgentName();
        }
        return a.getAgentId() != null ? a.getAgentId() : "Sans agent";
    }

    private static String label(Map<String, String> labels, Object code) {
        String v = code == null || code.toString().isBlank() ? "UNKNOWN" : code.toString().trim();
        return labels.getOrDefault(v.toUpperCase(Locale.ROOT), v);
    }

    private static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    private static Double share(Map<String, Object> row) {
        return ((Number) row.get("percentage")).doubleValue();
    }

    private static String decimal(double n) {
        return String.format(Locale.ROOT, "%.1f", n).replace(".0", "").replace('.', ',');
    }

    private static String percent(Double n) {
        return n == null ? NONE : decimal(n) + NB + "%";
    }

    private static String rate(long part, long total) {
        return total < MIN_SAMPLE ? NONE : percent(part * 100.0 / total);
    }

    private static String days(Double n) {
        return n == null ? NONE : Math.round(n) + NB + "j";
    }

    private static String delay(Double hours) {
        if (hours == null) {
            return NONE;
        }
        if (hours < 1) {
            return Math.round(hours * 60) + NB + "min";
        }
        return hours < 48 ? decimal(hours) + NB + "h" : days(hours / 24);
    }
}
