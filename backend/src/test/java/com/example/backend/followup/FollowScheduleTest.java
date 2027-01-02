package com.example.backend.followup;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class FollowScheduleTest {
    @Test
    void sundayAndEvening() {
        var saturday = LocalDateTime.parse("2027-01-02T19:00");
        assertThat(FollowSchedule.opening(saturday)).isEqualTo("2027-01-04T09:00");
        assertThat(FollowSchedule.due(saturday, 1)).isEqualTo("2027-01-04T09:00");
        assertThat(FollowSchedule.valid("delays", List.of(2, 5))).isTrue();
        assertThat(FollowSchedule.valid("delays", List.of(5, 2))).isFalse();
        assertThat(FollowSchedule.valid("delays", List.of(1, 2, 3, 4, 5))).isFalse();
    }

    @Test
    void agencyOpeningOverridesDefaults() {
        var hours =
                new com.example.backend.visits.VisitSettingsService.VisitSettings(
                        true, List.of(7), "11:30", "16:00", 30, 2, 7);
        assertThat(FollowSchedule.opening(LocalDateTime.parse("2027-01-02T12:00"), hours))
                .isEqualTo("2027-01-03T11:30");
        assertThat(FollowSchedule.opening(LocalDateTime.parse("2027-01-03T16:00"), hours))
                .isEqualTo("2027-01-10T11:30");
    }

    @Test
    void noThirdRetry() {
        var s = new FollowUpStep();
        for (int i = 0; i < 3; i++) s.delay(LocalDateTime.now());
        assertThat(s.getPostponed()).isEqualTo(2);
        assertThat(s.getStatus()).isEqualTo("SKIPPED");
    }
}
