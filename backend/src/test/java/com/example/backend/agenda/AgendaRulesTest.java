package com.example.backend.agenda;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class AgendaRulesTest {

    /** Un lundi à 8 h. */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 8, 0);

    private static final LocalDateTime TEN = NOW.withHour(10);

    private static void accepted(LocalDateTime start, LocalDateTime end) {
        assertThatCode(() -> AgendaRules.checkAppointment(start, end, NOW, false))
                .doesNotThrowAnyException();
    }

    private static void refused(String code, LocalDateTime start, LocalDateTime end) {
        assertThatThrownBy(() -> AgendaRules.checkAppointment(start, end, NOW, false))
                .hasMessageContaining(code);
    }

    @Test
    void trois_mois_au_plus() {
        // Le 28 mars 2027 est un dimanche : la direction peut confirmer, pas le lendemain.
        LocalDateTime last = LocalDateTime.of(2027, 3, 28, 18, 0);
        assertThatCode(() -> AgendaRules.checkAppointment(last, last.plusHours(1), NOW, true))
                .doesNotThrowAnyException();
        LocalDateTime tooFar = LocalDateTime.of(2027, 3, 29, 9, 0);
        assertThatThrownBy(
                        () ->
                                AgendaRules.checkAppointment(
                                        tooFar, tooFar.plusHours(1), NOW, true))
                .hasMessageContaining("AGENDA_TOO_FAR");
        refused("AGENDA_TOO_FAR", NOW.plusYears(2), NOW.plusYears(2).plusHours(1));
    }

    @Test
    void lundi_a_samedi_de_9_h_a_19_h() {
        accepted(NOW.withHour(9), NOW.withHour(10));
        accepted(NOW.withHour(18), NOW.withHour(19));
        accepted(TEN.plusDays(5), TEN.plusDays(5).plusHours(1));
        refused("AGENDA_OUTSIDE_HOURS", TEN.plusDays(6), TEN.plusDays(6).plusHours(1));
        refused("AGENDA_OUTSIDE_HOURS", NOW.withHour(8).plusMinutes(59), TEN);
        refused(
                "AGENDA_OUTSIDE_HOURS",
                NOW.withHour(18).plusMinutes(30),
                NOW.withHour(19).plusMinutes(1));
        assertThatCode(
                        () ->
                                AgendaRules.checkAppointment(
                                        NOW.withHour(20), NOW.withHour(21), NOW, true))
                .doesNotThrowAnyException();
    }

    @Test
    void quatre_heures_dans_la_meme_journee() {
        accepted(TEN, TEN.plusHours(4));
        refused("AGENDA_TOO_LONG", TEN, TEN.plusHours(4).plusMinutes(1));
        assertThatThrownBy(
                        () ->
                                AgendaRules.checkAppointment(
                                        NOW.withHour(23), NOW.plusDays(1).withHour(1), NOW, true))
                .hasMessageContaining("AGENDA_TOO_LONG");
    }

    @Test
    void pas_dans_le_passe() {
        LocalDateTime now = NOW.withHour(11);
        assertThatCode(
                        () ->
                                AgendaRules.checkAppointment(
                                        now.minusMinutes(5), now.plusHours(1), now, false))
                .doesNotThrowAnyException();
        assertThatThrownBy(
                        () ->
                                AgendaRules.checkAppointment(
                                        now.minusMinutes(6), now.plusHours(1), now, false))
                .hasMessageContaining("AGENDA_PAST");
        refused("AGENDA_ORDER", TEN, TEN);
    }

    @Test
    void creneau_personnel_de_nuit_et_de_30_jours() {
        assertThatCode(() -> AgendaRules.checkBlock(NOW.withHour(3), NOW.plusDays(29), NOW))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> AgendaRules.checkBlock(TEN, TEN.plusDays(31), NOW))
                .hasMessageContaining("AGENDA_TOO_LONG");
        assertThatThrownBy(() -> AgendaRules.checkBlock(NOW.minusHours(2), NOW, NOW))
                .hasMessageContaining("AGENDA_PAST");
        assertThatThrownBy(
                        () -> AgendaRules.checkBlock(NOW.plusMonths(4), NOW.plusMonths(5), NOW))
                .hasMessageContaining("AGENDA_TOO_FAR");
    }
}
