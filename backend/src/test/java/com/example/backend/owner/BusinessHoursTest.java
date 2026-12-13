package com.example.backend.owner;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class BusinessHoursTest {

    private static ZonedDateTime at(String local) {
        return java.time.LocalDateTime.parse(local).atZone(BusinessHours.ZONE);
    }

    @Test
    void sameDay_withinHours() {
        // Lundi 14 décembre 2026.
        assertThat(BusinessHours.minutesBetween(at("2026-12-14T10:00"), at("2026-12-14T12:30")))
                .isEqualTo(150);
    }

    @Test
    void outsideHours_countOnlyOpening() {
        assertThat(BusinessHours.minutesBetween(at("2026-12-14T07:00"), at("2026-12-14T20:00")))
                .isEqualTo(9 * 60);
    }

    @Test
    void fridayEvening_toMondayMorning_skipsWeekend() {
        // Vendredi 17 h -> lundi 10 h : 1 h vendredi + 1 h lundi.
        assertThat(BusinessHours.minutesBetween(at("2026-12-11T17:00"), at("2026-12-14T10:00")))
                .isEqualTo(120);
    }

    @Test
    void reversedRange_isZero() {
        assertThat(BusinessHours.minutesBetween(at("2026-12-14T12:00"), at("2026-12-14T10:00")))
                .isZero();
    }
}
