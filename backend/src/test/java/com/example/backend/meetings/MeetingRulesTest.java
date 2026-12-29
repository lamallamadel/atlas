package com.example.backend.meetings;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Bornes d'une réunion (SF-32, R-MTG-01 et R-MTG-02). */
class MeetingRulesTest {

    /** Un mercredi. */
    private static final LocalDateTime NOW = LocalDateTime.of(2027, 4, 7, 9, 0);

    private static void refused(String code, ThrowingCallable call) {
        assertThatThrownBy(call).hasMessageContaining(code);
    }

    private static ThrowingCallable at(LocalDateTime start, int minutes) {
        return () -> MeetingRules.checkTime(start, start.plusMinutes(minutes), NOW);
    }

    @Test
    void lastsFifteenMinutesToFourHoursTheSameDay() {
        LocalDateTime ten = NOW.withHour(10);
        refused("MEETING_DURATION", at(ten, 14));
        refused("MEETING_DURATION", at(ten, 241));
        refused("MEETING_DURATION", at(NOW.withHour(23), 90));
        refused("MEETING_DURATION", () -> MeetingRules.checkTime(null, ten, NOW));
        refused("MEETING_DURATION", () -> MeetingRules.checkTime(ten, null, NOW));
        assertThatCode(at(ten, 15)).doesNotThrowAnyException();
        assertThatCode(at(ten, 240)).doesNotThrowAnyException();
    }

    @Test
    void startsNowOrLaterWithinThreeMonths() {
        refused("Choisissez une date et une heure à venir.", at(NOW.minusMinutes(6), 60));
        assertThatCode(at(NOW.minusMinutes(4), 60)).doesNotThrowAnyException();
        refused("MEETING_TOO_FAR", at(NOW.plusMonths(3).plusDays(1), 60));
        // La limite est un jour, comme à l'écran : plus tard que maintenant, ce jour-là passe.
        assertThatCode(at(NOW.plusMonths(3).toLocalDate().atTime(23, 0), 30))
                .doesNotThrowAnyException();
        assertThatCode(at(NOW.plusMonths(3), 60)).doesNotThrowAnyException();
    }

    @Test
    void anyHourSuitsAnInternalMeeting() {
        assertThatCode(at(LocalDateTime.of(2027, 4, 11, 21, 0), 60)).doesNotThrowAnyException();
    }

    @Test
    void gathersTwoToThirtyMembers() {
        refused("Invitez au moins un collègue.", () -> MeetingRules.checkCount(1));
        refused("MEETING_PARTICIPANTS", () -> MeetingRules.checkCount(31));
        assertThatCode(() -> MeetingRules.checkCount(2)).doesNotThrowAnyException();
        assertThatCode(() -> MeetingRules.checkCount(30)).doesNotThrowAnyException();
    }

    @Test
    void hasATitle() {
        refused("MEETING_TITLE: Donnez un titre à la réunion.", () -> MeetingRules.title("  "));
        refused("MEETING_TITLE", () -> MeetingRules.title(null));
        refused("MEETING_TITLE", () -> MeetingRules.title("x".repeat(121)));
        assertThatCode(() -> MeetingRules.title("x".repeat(120))).doesNotThrowAnyException();
    }
}
