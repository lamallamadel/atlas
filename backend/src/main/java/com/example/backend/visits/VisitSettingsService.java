package com.example.backend.visits;

import com.example.backend.entity.OrganizationSettings;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réglages de la réservation de visites en ligne d'une agence ({@code organization_settings},
 * section {@value #SECTION}). Désactivée par défaut : l'agence choisit ses jours et heures de
 * visite avant d'ouvrir ses créneaux au public.
 */
@Service
public class VisitSettingsService {

    static final String SECTION = "visits";
    static final List<Integer> SLOT_LENGTHS = List.of(30, 45, 60, 90);

    /**
     * @param enabled créneaux ouverts au public
     * @param days jours de visite (1 = lundi … 7 = dimanche)
     * @param start première heure de visite (« 10:00 »)
     * @param end fin de la dernière visite (« 18:00 »)
     * @param slotMinutes durée d'une visite, trajet compris
     * @param minNoticeHours délai minimum entre la réservation et la visite
     * @param horizonDays jours ouverts à la réservation
     */
    public record VisitSettings(
            boolean enabled,
            List<Integer> days,
            String start,
            String end,
            int slotMinutes,
            int minNoticeHours,
            int horizonDays) {

        static VisitSettings defaults() {
            return new VisitSettings(false, List.of(1, 2, 3, 4, 5, 6), "10:00", "18:00", 45, 3, 14);
        }

        LocalTime startTime() {
            return LocalTime.parse(start);
        }

        LocalTime endTime() {
            return LocalTime.parse(end);
        }
    }

    private final OrganizationSettingsRepository settings;

    public VisitSettingsService(OrganizationSettingsRepository settings) {
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public VisitSettings get(String orgId) {
        VisitSettings d = VisitSettings.defaults();
        Map<?, ?> section =
                settings.findByOrgId(orgId)
                        .map(OrganizationSettings::getSettings)
                        .map(all -> all.get(SECTION))
                        .filter(Map.class::isInstance)
                        .map(Map.class::cast)
                        .orElse(Map.of());
        try {
            return new VisitSettings(
                    Boolean.TRUE.equals(section.get("enabled")),
                    days(section.get("days"), d.days()),
                    time(section.get("start"), d.start()),
                    time(section.get("end"), d.end()),
                    integer(section.get("slotMinutes"), d.slotMinutes()),
                    integer(section.get("minNoticeHours"), d.minNoticeHours()),
                    integer(section.get("horizonDays"), d.horizonDays()));
        } catch (RuntimeException e) {
            return d;
        }
    }

    /** Enregistre les réglages ; réservé à l'administrateur et aux managers. */
    @Transactional
    public VisitSettings update(String orgId, VisitSettings next) {
        if (!AccessPolicy.isManagerOrAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN: seuls l'administrateur et les managers règlent les visites.");
        }
        validate(next);
        OrganizationSettings entity =
                settings.findByOrgId(orgId)
                        .orElseGet(
                                () -> {
                                    OrganizationSettings created = new OrganizationSettings();
                                    created.setOrgId(orgId);
                                    return created;
                                });
        Map<String, Object> all =
                entity.getSettings() == null
                        ? new HashMap<>()
                        : new HashMap<>(entity.getSettings());
        Map<String, Object> section = new HashMap<>();
        section.put("enabled", next.enabled());
        section.put("days", next.days().stream().distinct().sorted().toList());
        section.put("start", next.start());
        section.put("end", next.end());
        section.put("slotMinutes", next.slotMinutes());
        section.put("minNoticeHours", next.minNoticeHours());
        section.put("horizonDays", next.horizonDays());
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.save(entity);
        return get(orgId);
    }

    static void validate(VisitSettings s) {
        if (s == null || s.days() == null || s.days().isEmpty()) {
            throw invalid("Choisissez au moins un jour de visite.");
        }
        if (s.days().stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw invalid("Jour de visite inconnu.");
        }
        LocalTime start;
        LocalTime end;
        try {
            start = LocalTime.parse(s.start());
            end = LocalTime.parse(s.end());
        } catch (DateTimeParseException | NullPointerException e) {
            throw invalid("Heures au format HH:MM.");
        }
        if (!SLOT_LENGTHS.contains(s.slotMinutes())) {
            throw invalid("Durée de visite : 30, 45, 60 ou 90 minutes.");
        }
        if (!end.isAfter(start.plusMinutes(s.slotMinutes() - 1L))) {
            throw invalid("La plage horaire doit contenir au moins une visite.");
        }
        if (s.minNoticeHours() < 1 || s.minNoticeHours() > 72) {
            throw invalid("Délai de prévenance : entre 1 et 72 heures.");
        }
        if (s.horizonDays() < 1 || s.horizonDays() > 60) {
            throw invalid("Réservation ouverte entre 1 et 60 jours à l'avance.");
        }
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_SETTINGS: " + message);
    }

    private static List<Integer> days(Object value, List<Integer> fallback) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return fallback;
        }
        return list.stream().map(v -> ((Number) v).intValue()).toList();
    }

    private static String time(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String s = String.valueOf(value);
        LocalTime.parse(s);
        return s;
    }

    private static int integer(Object value, int fallback) {
        return value instanceof Number n ? n.intValue() : fallback;
    }
}
