package com.example.backend.owner;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Heures ouvrées de l'équipe Atlas pour la modération (spec 13, Q6) : du lundi au vendredi, de 9 h
 * à 18 h, heure de Casablanca. Les jours fériés ne sont pas déduits.
 */
public final class BusinessHours {

    public static final ZoneId ZONE = ZoneId.of("Africa/Casablanca");
    static final LocalTime OPEN = LocalTime.of(9, 0);
    static final LocalTime CLOSE = LocalTime.of(18, 0);

    private BusinessHours() {}

    /** Minutes ouvrées entre deux instants (0 si {@code to} précède {@code from}). */
    public static long minutesBetween(ZonedDateTime from, ZonedDateTime to) {
        ZonedDateTime start = from.withZoneSameInstant(ZONE);
        ZonedDateTime end = to.withZoneSameInstant(ZONE);
        if (!end.isAfter(start)) {
            return 0;
        }
        long minutes = 0;
        for (LocalDate day = start.toLocalDate();
                !day.isAfter(end.toLocalDate());
                day = day.plusDays(1)) {
            if (day.getDayOfWeek() == DayOfWeek.SATURDAY
                    || day.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            ZonedDateTime open = day.atTime(OPEN).atZone(ZONE);
            ZonedDateTime close = day.atTime(CLOSE).atZone(ZONE);
            ZonedDateTime a = start.isAfter(open) ? start : open;
            ZonedDateTime b = end.isBefore(close) ? end : close;
            if (b.isAfter(a)) {
                minutes += Duration.between(a, b).toMinutes();
            }
        }
        return minutes;
    }
}
