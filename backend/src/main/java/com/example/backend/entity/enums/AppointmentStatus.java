package com.example.backend.entity.enums;

public enum AppointmentStatus {
    SCHEDULED,
    CONFIRMED,
    COMPLETED,
    CANCELLED,
    RESCHEDULED;

    /** Rendez-vous qui doit encore avoir lieu : la même règle sur tous les écrans. */
    public static final java.util.Set<AppointmentStatus> PLANNED =
            java.util.Set.of(SCHEDULED, CONFIRMED, RESCHEDULED);
}
