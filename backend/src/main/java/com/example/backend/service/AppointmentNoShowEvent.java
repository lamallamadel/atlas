package com.example.backend.service;

/** Le client a été noté absent, ou cette note a été corrigée. */
public record AppointmentNoShowEvent(Long appointmentId, boolean absent) {}
