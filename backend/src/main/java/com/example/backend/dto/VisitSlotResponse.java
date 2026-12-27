package com.example.backend.dto;

import java.time.LocalDateTime;

/** Créneau proposé pour une visite, libre dans l'agenda de l'agent. */
public record VisitSlotResponse(LocalDateTime startTime, LocalDateTime endTime) {}
