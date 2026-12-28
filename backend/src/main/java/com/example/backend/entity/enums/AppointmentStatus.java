package com.example.backend.entity.enums;

public enum AppointmentStatus {
    SCHEDULED,
    CONFIRMED,
    COMPLETED,
    CANCELLED,
    RESCHEDULED,
    /** Le client n'est pas venu ; noté par l'agent une fois l'heure passée. */
    NO_SHOW;

    /** Rendez-vous qui doit encore avoir lieu : la même règle sur tous les écrans. */
    public static final java.util.Set<AppointmentStatus> PLANNED =
            java.util.Set.of(SCHEDULED, CONFIRMED, RESCHEDULED);

    /** N'a pas eu lieu : ne prend plus de créneau et ne compte pas comme une visite. */
    public static final java.util.Set<AppointmentStatus> NOT_HELD =
            java.util.Set.of(CANCELLED, NO_SHOW);
}
