package com.example.backend.event;

/**
 * Un rendez-vous est annulé ou supprimé par l'agence. Publié dans la transaction de l'agence : une
 * réservation en ligne liée libère alors son créneau ({@code VisitBookingService}).
 */
public record AppointmentCancelledEvent(Long appointmentId, String orgId) {}
