package com.example.backend.meetings;

import java.time.Duration;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Bornes d'une réunion (SF-32, R-MTG-01 et R-MTG-02). Réunion interne : aucune heure interdite. */
final class MeetingRules {

    static final int MAX_PARTICIPANTS = 30;
    static final int MONTHS_AHEAD = 3;
    static final int INSTANT_MINUTES = 30;
    static final int OPENS_MINUTES_BEFORE = 10;
    static final int MAX_AGENDA = 50;

    private static final Duration SHORTEST = Duration.ofMinutes(15);
    private static final Duration LONGEST = Duration.ofHours(4);
    private static final int LATE_MINUTES = 5;
    private static final int TITLE = 120;
    private static final int AGENDA_TITLE = 200;

    private MeetingRules() {}

    static void checkTime(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        if (start == null
                || end == null
                || !start.toLocalDate().equals(end.toLocalDate())
                || Duration.between(start, end).compareTo(SHORTEST) < 0
                || Duration.between(start, end).compareTo(LONGEST) > 0) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_DURATION: une réunion dure de 15 minutes à 4 heures, dans la même"
                            + " journée.");
        }
        if (start.isBefore(now.minusMinutes(LATE_MINUTES))) {
            throw refused(HttpStatus.BAD_REQUEST, "MEETING_PAST: cette heure est déjà passée.");
        }
        if (start.isAfter(now.plusMonths(MONTHS_AHEAD))) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_TOO_FAR: une réunion se planifie 3 mois à l'avance au plus.");
        }
    }

    /** Hôte compris. */
    static void checkCount(int participants) {
        if (participants < 2 || participants > MAX_PARTICIPANTS) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_PARTICIPANTS: une réunion réunit de 2 à 30 personnes, vous compris.");
        }
    }

    static String title(String value) {
        String title = value == null ? "" : value.strip();
        if (title.isEmpty() || title.length() > TITLE) {
            throw refused(
                    HttpStatus.BAD_REQUEST,
                    "MEETING_TITLE: donnez un titre de 120 caractères au plus.");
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
