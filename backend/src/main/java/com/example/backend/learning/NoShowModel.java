package com.example.backend.learning;

import com.example.backend.util.DbTime;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Risque d'absence à un rendez-vous (SF-27, A17). Un modèle commun à la plateforme, entraîné chaque
 * mois à partir de 300 rendez-vous passés dont 30 absences, et activé par le brain seulement s'il
 * fait mieux que le taux moyen. Sans modèle : {@value #DEFAULT}, le risque moyen d'avant.
 */
@Component
public class NoShowModel {

    public static final double DEFAULT = 0.3;

    private static final Logger log = LoggerFactory.getLogger(NoShowModel.class);

    private static final String COLUMNS =
            "SELECT a.id, a.dossier_id, a.created_at, a.start_time, a.end_time, a.status,"
                    + " d.source, d.case_type FROM appointment a JOIN dossier d ON d.id ="
                    + " a.dossier_id AND d.org_id = a.org_id WHERE d.archived_at IS NULL";

    private record Row(
            long id, long dossierId, String status, NoShowFeatures.Appointment appointment) {}

    private final JdbcTemplate jdbc;
    private final ConversionModelClient models;
    private final LearningDataService learning;

    public NoShowModel(
            JdbcTemplate jdbc, ConversionModelClient models, LearningDataService learning) {
        this.jdbc = jdbc;
        this.models = models;
        this.learning = learning;
    }

    @Scheduled(cron = "${atlas.learning.no-show-cron:0 30 2 1 * *}")
    public void trainMonthly() {
        try {
            log.info("Modèle d'absences : {}", train());
        } catch (RuntimeException e) {
            log.warn("Modèle d'absences non entraîné ({})", e.getMessage());
        }
    }

    /** Statut de l'entraînement ; rien n'est envoyé sous le seuil. */
    public String train() {
        List<Map<String, Object>> samples = trainingSet();
        long absent = samples.stream().filter(s -> Integer.valueOf(1).equals(s.get("label"))).count();
        if (samples.size() < learning.minSamples()
                || absent < learning.minPerClass()
                || samples.size() - absent < learning.minPerClass()) {
            return "insufficient_data";
        }
        Map<String, Object> body = new HashMap<>();
        body.put("samples", samples);
        body.put("feature_version", NoShowFeatures.VERSION);
        Map<String, Object> result = models.trainNoShow(body);
        return result == null ? "error" : String.valueOf(result.get("status"));
    }

    /** Rendez-vous passés dont on sait si le client est venu, toutes agences, sans identité. */
    List<Map<String, Object>> trainingSet() {
        List<Row> rows =
                rows(COLUMNS + " AND a.start_time < ?", DbTime.toDb(LocalDateTime.now()));
        Map<Long, List<NoShowFeatures.Visit>> byDossier = visits(rows);
        List<Map<String, Object>> samples = new ArrayList<>();
        for (Row r : rows) {
            if ("NO_SHOW".equals(r.status()) || "COMPLETED".equals(r.status())) {
                samples.add(
                        Map.of(
                                "features",
                                NoShowFeatures.of(
                                        r.appointment(), byDossier.get(r.dossierId())),
                                "label",
                                "NO_SHOW".equals(r.status()) ? 1 : 0));
            }
        }
        return samples;
    }

    public double predict(String orgId, Long appointmentId) {
        List<Row> rows =
                rows(
                        COLUMNS
                                + " AND a.org_id = ? AND a.dossier_id = (SELECT x.dossier_id FROM"
                                + " appointment x WHERE x.id = ? AND x.org_id = a.org_id)",
                        orgId,
                        appointmentId);
        Row row = rows.stream().filter(r -> appointmentId.equals(r.id())).findFirst().orElse(null);
        if (row == null) {
            return DEFAULT;
        }
        try {
            Map<String, Object> result =
                    models.predictNoShow(
                            Map.of(
                                    "features",
                                    NoShowFeatures.of(
                                            row.appointment(),
                                            visits(rows).get(row.dossierId())),
                                    "feature_version",
                                    NoShowFeatures.VERSION));
            return result != null && result.get("probability") instanceof Number n
                    ? n.doubleValue()
                    : DEFAULT;
        } catch (WebClientResponseException.NotFound e) {
            return DEFAULT;
        } catch (RuntimeException e) {
            log.warn("Risque d'absence indisponible ({})", e.getMessage());
            return DEFAULT;
        }
    }

    private static Map<Long, List<NoShowFeatures.Visit>> visits(List<Row> rows) {
        Map<Long, List<NoShowFeatures.Visit>> m = new HashMap<>();
        rows.forEach(
                r ->
                        m.computeIfAbsent(r.dossierId(), k -> new ArrayList<>())
                                .add(
                                        new NoShowFeatures.Visit(
                                                r.appointment().start(), r.status())));
        return m;
    }

    private List<Row> rows(String sql, Object... args) {
        return jdbc.query(
                sql,
                (rs, i) -> {
                    String source = rs.getString("source");
                    String type = rs.getString("case_type");
                    return new Row(
                            rs.getLong("id"),
                            rs.getLong("dossier_id"),
                            rs.getString("status"),
                            new NoShowFeatures.Appointment(
                                    DbTime.fromDb(rs.getObject("created_at")),
                                    DbTime.fromDb(rs.getObject("start_time")),
                                    DbTime.fromDb(rs.getObject("end_time")),
                                    source != null && source.toUpperCase().contains("PORTAIL"),
                                    type != null && type.endsWith("_RENT")));
                },
                args);
    }
}
