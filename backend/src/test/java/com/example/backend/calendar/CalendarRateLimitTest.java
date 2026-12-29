package com.example.backend.calendar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.integrations.connections.IntegrationTransientException;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/**
 * Une limite de débit du fournisseur d'agenda est une panne passagère, avec le délai qu'il demande,
 * et jamais un accès retiré (SF-15, EX-INT-008, R-INT-08).
 */
class CalendarRateLimitTest {

    @Test
    void googleRateLimitReasonsAreRecognised() {
        assertThat(
                        CalendarHttp.rateLimited(
                                "{\"error\":{\"errors\":[{\"reason\":\"userRateLimitExceeded\"}]}}"))
                .isTrue();
        assertThat(CalendarHttp.rateLimited("{\"error\":{\"status\":\"RATE_LIMIT_EXCEEDED\"}}"))
                .isTrue();
        assertThat(
                        CalendarHttp.rateLimited(
                                "{\"error\":{\"errors\":[{\"reason\":\"insufficientPermissions\"}]}}"))
                .isFalse();
        assertThat(CalendarHttp.rateLimited(null)).isFalse();
    }

    @Test
    void retryAfterIsReadInSecondsOnly() {
        assertThat(CalendarHttp.retryAfter("120")).isEqualTo(Duration.ofMinutes(2));
        assertThat(CalendarHttp.retryAfter(" 30 ")).isEqualTo(Duration.ofSeconds(30));
        assertThat(CalendarHttp.retryAfter("Wed, 21 Oct 2026 07:28:00 GMT")).isNull();
        assertThat(CalendarHttp.retryAfter("0")).isNull();
        assertThat(CalendarHttp.retryAfter(null)).isNull();
        assertThat(CalendarHttp.retryAfter("999999")).isEqualTo(Duration.ofDays(1));
    }

    @Test
    void aRateLimitBecomesATransientErrorWithTheDelay() {
        assertThatThrownBy(
                        () ->
                                CalendarConnector.translated(
                                        () -> {
                                            throw new CalendarProvider.ProviderException(
                                                    "RATE_LIMITED", Duration.ofMinutes(10));
                                        }))
                .isInstanceOfSatisfying(
                        IntegrationTransientException.class,
                        e -> {
                            assertThat(e.code()).isEqualTo("HTTP_429");
                            assertThat(e.retryAfter()).isEqualTo(Duration.ofMinutes(10));
                        });
    }
}
