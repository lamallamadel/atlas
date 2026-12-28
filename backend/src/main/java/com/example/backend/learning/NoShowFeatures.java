package com.example.backend.learning;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Variables du modèle d'absences (SF-27, A17), les mêmes pour apprendre et pour prédire. Toutes
 * connues avant le rendez-vous : son issue, ou ce qui se passe après, n'y entre jamais.
 */
public final class NoShowFeatures {

    public static final String VERSION = "ns-v1";

    /** Un rendez-vous du même dossier. */
    public record Visit(LocalDateTime start, String status) {}

    public record Appointment(
            LocalDateTime created,
            LocalDateTime start,
            LocalDateTime end,
            boolean fromPortal,
            boolean rental) {}

    private NoShowFeatures() {}

    public static Map<String, Double> of(Appointment a, Collection<Visit> sameDossier) {
        Map<String, Double> f = new LinkedHashMap<>();
        LocalDateTime created = a.created() == null ? a.start() : a.created();
        f.put("lead_days", Math.max(0, Duration.between(created, a.start()).toMinutes() / 1440.0));
        f.put("duration_min", (double) Duration.between(a.start(), a.end()).toMinutes());
        f.put("hour", (double) a.start().getHour());
        f.put("weekday", (double) a.start().getDayOfWeek().getValue());
        f.put("from_portal", a.fromPortal() ? 1.0 : 0.0);
        f.put("rental", a.rental() ? 1.0 : 0.0);
        f.put("past_no_shows", before(a, sameDossier, "NO_SHOW"));
        f.put("past_held", before(a, sameDossier, "COMPLETED"));
        f.put("past_cancelled", before(a, sameDossier, "CANCELLED"));
        return f;
    }

    /** Rendez-vous déjà passés au moment où celui-ci a été pris. */
    private static double before(Appointment a, Collection<Visit> visits, String status) {
        LocalDateTime known = a.created() == null ? a.start() : a.created();
        return visits.stream()
                .filter(v -> status.equals(v.status()) && v.start().isBefore(known))
                .count();
    }
}
