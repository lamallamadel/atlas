package com.example.backend.utils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Heure à venir où l'agenda accepte un rendez-vous, quel que soit le moment du test. */
public final class OpenSlot {

    private OpenSlot() {}

    /** Dans {@code days} jours ouvrables (lundi à samedi), à {@code hour} heures. */
    public static LocalDateTime in(int days, int hour) {
        LocalDate day = LocalDate.now();
        for (int left = days; left > 0; ) {
            day = day.plusDays(1);
            if (day.getDayOfWeek() != DayOfWeek.SUNDAY) {
                left--;
            }
        }
        return day.atTime(hour, 0);
    }

    public static LocalDateTime nextSunday() {
        LocalDate day = LocalDate.now().plusDays(1);
        while (day.getDayOfWeek() != DayOfWeek.SUNDAY) {
            day = day.plusDays(1);
        }
        return day.atTime(10, 0);
    }
}
