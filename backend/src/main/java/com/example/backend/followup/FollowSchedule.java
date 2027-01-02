package com.example.backend.followup;

import java.time.*;
import java.util.*;

public final class FollowSchedule {
    private FollowSchedule() {}

    public static boolean valid(String key, Object value) {
        if ("managerApproval".equals(key)) return value instanceof Boolean;
        if (!(value instanceof List<?> items) || items.isEmpty() || items.size() > 4) return false;
        if ("channels".equals(key))
            return items.stream()
                            .allMatch(
                                    x ->
                                            x instanceof String
                                                    && Set.of("EMAIL", "WHATSAPP", "SMS")
                                                            .contains(x))
                    && new HashSet<>(items).size() == items.size();
        if (!"delays".equals(key)) return false;
        int last = 0;
        for (Object item : items) {
            if (!(item instanceof Integer n) || n <= last || n > 60) return false;
            last = n;
        }
        return true;
    }

    static LocalDateTime opening(
            LocalDateTime time,
            com.example.backend.visits.VisitSettingsService.VisitSettings settings) {
        if (!settings.enabled() || settings.days().isEmpty()) return opening(time);
        LocalTime start = LocalTime.parse(settings.start()), end = LocalTime.parse(settings.end());
        for (int i = 0; i <= 7; i++) {
            var date = time.toLocalDate().plusDays(i);
            if (!settings.days().contains(date.getDayOfWeek().getValue())) continue;
            var earliest = date.atTime(start);
            if (time.isBefore(earliest)) return earliest;
            if (time.isBefore(date.atTime(end))) return time;
        }
        return opening(time);
    }

    static LocalDateTime opening(LocalDateTime time) {
        if (time.getHour() >= 19) time = time.toLocalDate().plusDays(1).atStartOfDay();
        if (time.getDayOfWeek() == DayOfWeek.SUNDAY)
            time = time.toLocalDate().plusDays(1).atStartOfDay();
        return time.getHour() < 9 ? time.toLocalDate().atTime(9, 0) : time;
    }

    static LocalDateTime due(LocalDateTime now, int days) {
        return opening(now.toLocalDate().plusDays(days).atTime(9, 0));
    }
}
