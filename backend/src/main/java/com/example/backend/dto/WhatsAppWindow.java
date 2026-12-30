package com.example.backend.dto;

import java.time.LocalDateTime;

/**
 * Ce que l'agent peut écrire au client sur WhatsApp maintenant.
 *
 * @param state OPEN (réponse libre), TEMPLATE_ONLY (le client n'a pas écrit dans les 24 h),
 *     NOT_LINKED (l'agence n'a pas relié WhatsApp) ou NO_PHONE
 * @param until fin de la réponse libre ; null si elle n'est pas ouverte
 */
public record WhatsAppWindow(String state, LocalDateTime until) {}
