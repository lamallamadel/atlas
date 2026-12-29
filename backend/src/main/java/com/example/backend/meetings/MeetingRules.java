package com.example.backend.meetings;

import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Bornes d'une réunion (SF-32, R-MTG-01 et R-MTG-02). Réunion interne : aucune heure interdite. */
public final class MeetingRules {

    public static final int MAX_PARTICIPANTS = 30;
    static final int MONTHS_AHEAD = 3;
    static final int INSTANT_MINUTES = 30;
    static final int OPENS_MINUTES_BEFORE = 10;

    /** Au-delà, une réunion commencée ne s'annonce plus. */
    static final int REMINDER_LATE_MINUTES = 5;

    static final int MAX_AGENDA = 50;

    private static final int MIN_WEEKS = 2;
    private static final int MAX_WEEKS = 12;

    private static final Duration SHORTEST = Duration.ofMinutes(15);
    private static final Duration LONGEST = Duration.ofHours(4);
    private static final int LATE_MINUTES = 5;
    private static final int TITLE = 120;
    private static final int AGENDA_TITLE = 200;

    private MeetingRules() {}

    static void checkTime(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (start == null || end == null || !start.toLocalDate().equals(end.toLocalDate())) {
            throw refusedDuration();
        }
        checkDuration(start, end);
        if (start.isBefore(now.minusMinutes(LATE_MINUTES))) {
            throw refusedPast();
        }
        // Au jour près, comme l'agenda et le calendrier de l'écran.
        if (start.toLocalDate().isAfter(now.toLocalDate().plusMonths(MONTHS_AHEAD))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_TOO_FAR: une réunion se planifie 3 mois à l'avance au plus.");
        }
    }

    /** Réunion commencée, prolongée ou raccourcie : elle peut passer minuit. */
    static void checkNewEnd(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (end == null) {
            throw refusedDuration();
        }
        checkDuration(start, end);
        if (!end.isAfter(now)) {
            throw refusedPast();
        }
    }

    private static void checkDuration(LocalDateTime start, LocalDateTime end) {
        Duration d = Duration.between(start, end);
        if (d.compareTo(SHORTEST) < 0 || d.compareTo(LONGEST) > 0) {
            throw refusedDuration();
        }
    }

    private static ResponseStatusException refusedDuration() {
        return refused(
                HttpStatus.BAD_REQUEST,
                "MEETING_DURATION: une réunion dure de 15 minutes à 4 heures, dans la même"
                        + " journée.");
    }

    private static ResponseStatusException refusedPast() {
        return refused(
                HttpStatus.BAD_REQUEST, "MEETING_PAST: Choisissez une date et une heure à venir.");
    }

    /** Nombre de réunions à créer : une seule sans répétition. */
    static int occurrences(Integer weeks) {
        if (weeks == null) {
            return 1;
        }
        if (weeks < MIN_WEEKS || weeks > MAX_WEEKS) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_WEEKS: une réunion se répète de 2 à 12 semaines.");
        }
        return weeks;
    }

    /** Heure où la salle ouvre. */
    static LocalDateTime opening(LocalDateTime start) {
        return start.minusMinutes(OPENS_MINUTES_BEFORE);
    }

    static boolean startsSoon(LocalDateTime start, LocalDateTime now) {
        return !start.isAfter(now.plusMinutes(OPENS_MINUTES_BEFORE))
                && !start.isBefore(now.minusMinutes(REMINDER_LATE_MINUTES));
    }

    /** Hôte compris. */
    static void checkCount(int participants) {
        if (participants < 2) {
            throw refused(
                    HttpStatus.BAD_REQUEST, "MEETING_PARTICIPANTS: Invitez au moins un collègue.");
        }
        if (participants > MAX_PARTICIPANTS) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_PARTICIPANTS: une réunion réunit 30 personnes au plus, hôte"
                            + " compris.");
        }
    }

    static String title(String value) {
        String title = value == null ? "" : value.strip();
        if (title.isEmpty()) {
            throw refused(HttpStatus.BAD_REQUEST, "MEETING_TITLE: Donnez un titre à la réunion.");
        }
        if (title.length() > TITLE) {
            throw refused(
                    HttpStatus.BAD_REQUEST, "MEETING_TITLE: le titre fait 120 caractères au plus.");
        }
        return title;
    }

    static String agendaTitle(String title) {
        if (title.length() > AGENDA_TITLE) {
            throw refusedAgenda();
        }
        return title;
    }

    static ResponseStatusException refusedAgenda() {
        return refused(
                HttpStatus.BAD_REQUEST,
                "MEETING_AGENDA: 50 points au plus, de 200 caractères chacun.");
    }

    static ResponseStatusException refused(HttpStatus status, String reason) {
        return new ResponseStatusException(status, reason);
    }
}
