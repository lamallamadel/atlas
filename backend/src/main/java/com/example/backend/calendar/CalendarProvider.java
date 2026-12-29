package com.example.backend.calendar;

import java.time.Instant;
import java.util.List;

/** Un agenda externe (Google Agenda, Outlook) : connexion OAuth, événements, plages occupées. */
public interface CalendarProvider {

    String GOOGLE = "GOOGLE";
    String MICROSOFT = "MICROSOFT";

    record Tokens(String accessToken, String refreshToken, long expiresInSeconds) {}

    /** Événement poussé depuis un rendez-vous Atlas (heures en UTC). */
    record Event(String title, String description, String location, Instant start, Instant end) {}

    record Interval(Instant start, Instant end) {}

    /** Accès refusé par le fournisseur (jeton révoqué, consentement retiré) : à reconnecter. */
    class AuthException extends RuntimeException {
        public AuthException(String message) {
            super(message);
        }
    }

    /**
     * Autre échec du fournisseur (réseau, quota, réponse illisible). {@code retryAfter} : délai
     * demandé par le fournisseur après une limite de débit, ou {@code null}.
     */
    class ProviderException extends RuntimeException {
        private final java.time.Duration retryAfter;

        public ProviderException(String message) {
            this(message, null);
        }

        public ProviderException(String message, java.time.Duration retryAfter) {
            super(message);
            this.retryAfter = retryAfter;
        }

        public java.time.Duration retryAfter() {
            return retryAfter;
        }
    }

    String id();

    /** Identifiants OAuth de la plateforme présents : la connexion peut être proposée. */
    boolean configured();

    String authorizationUrl(String state, String redirectUri);

    Tokens exchange(String code, String redirectUri);

    Tokens refresh(String refreshToken);

    String accountEmail(String accessToken);

    String createEvent(String accessToken, Event event);

    void updateEvent(String accessToken, String eventId, Event event);

    void deleteEvent(String accessToken, String eventId);

    List<Interval> busy(String accessToken, Instant from, Instant to);
}
