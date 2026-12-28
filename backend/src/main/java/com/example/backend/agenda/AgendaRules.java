package com.example.backend.agenda;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Quand un rendez-vous peut avoir lieu (décisions du 2026-12-28). Sans base ni utilisateur. */
public final class AgendaRules {

    public static final LocalTime DAY_START = LocalTime.of(9, 0);
    public static final LocalTime DAY_END = LocalTime.of(19, 0);
    public static final int MONTHS_AHEAD = 3;
    public static final Duration MAX_APPOINTMENT = Duration.ofHours(4);
    public static final int MAX_BLOCK_DAYS = 30;

    /** Le temps de remplir le formulaire pour un rendez-vous qui commence maintenant. */
    static final Duration PAST_TOLERANCE = Duration.ofMinutes(5);

    private AgendaRules() {}

    /**
     * @param outsideHoursAccepted la direction a confirmé un horaire inhabituel
     */
    public static void checkAppointment(
            LocalDateTime start,
            LocalDateTime end,
            LocalDateTime now,
            boolean outsideHoursAccepted) {
        requireOrder(start, end);
        if (start.isBefore(now.minus(PAST_TOLERANCE))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_PAST: ce moment est déjà passé, choisissez une date à venir.");
        }
        requireNear(start, now);
        if (Duration.between(start, end).compareTo(MAX_APPOINTMENT) > 0
                || !start.toLocalDate().equals(end.toLocalDate())) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_TOO_LONG: un rendez-vous dure 4 heures au plus, dans la même"
                            + " journée.");
        }
        if (!outsideHoursAccepted && !withinHours(start, end)) {
            throw refused(
                    HttpStatus.CONFLICT,
                    "AGENDA_OUTSIDE_HOURS: les rendez-vous se prennent du lundi au samedi, de 9 h"
                            + " à 19 h.");
        }
    }

    /** Créneau personnel : tout horaire, plusieurs jours pour un congé. */
    public static void checkBlock(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        requireOrder(start, end);
        if (!end.isAfter(now)) {
            throw refused(HttpStatus.BAD_REQUEST, "AGENDA_PAST: ce créneau est déjà passé.");
        }
        requireNear(start, now);
        if (end.isAfter(start.plusDays(MAX_BLOCK_DAYS))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_TOO_LONG: un créneau personnel dure 30 jours au plus.");
        }
    }

    public static boolean withinHours(LocalDateTime start, LocalDateTime end) {
        return start.getDayOfWeek() != DayOfWeek.SUNDAY
                && start.toLocalDate().equals(end.toLocalDate())
                && !start.toLocalTime().isBefore(DAY_START)
                && !end.toLocalTime().isAfter(DAY_END);
    }

    private static void requireOrder(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw refused(HttpStatus.BAD_REQUEST, "AGENDA_ORDER: la fin doit suivre le début.");
        }
    }

    private static void requireNear(LocalDateTime start, LocalDateTime now) {
        if (start.toLocalDate().isAfter(now.toLocalDate().plusMonths(MONTHS_AHEAD))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_TOO_FAR: l'agenda s'ouvre 3 mois à l'avance au plus.");
        }
    }

    /** Phrase d'un refus sans son code, pour un assistant ; les autres refus restent tels quels. */
    public static String sentence(String reason) {
        return reason == null ? null : reason.replaceFirst("^AGENDA_[A-Z_]+: ", "");
    }

    static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
