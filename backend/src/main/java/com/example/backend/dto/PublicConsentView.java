package com.example.backend.dto;

import java.time.LocalDateTime;

/**
 * Ce que voit le client sur la page de confirmation : rien de plus que son prénom, le canal et la
 * finalité. status : PENDING, ANSWERED ou EXPIRED ; decision : ACCEPT ou REFUSE une fois répondu.
 * {@code consentText} est le texte que la page affiche, ligne par ligne, et que la réponse
 * enregistre comme preuve avec {@code consentTextVersion} (SF-31, EX-QDD-031).
 */
public record PublicConsentView(
        String status,
        String decision,
        String channel,
        String consentType,
        String clientFirstName,
        LocalDateTime expiresAt,
        String consentText,
        String consentTextVersion) {}
