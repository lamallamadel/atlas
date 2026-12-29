package com.example.backend.calendar;

import java.time.Instant;
import java.util.List;

/** Un agenda externe (Google Agenda, Outlook) : connexion OAuth, événements, plages occupées. */
public interface CalendarProvider {

    String GOOGLE = "GOOGLE";
    String MICROSOFT = "MICROSOFT";

    record Tokens(String accessToken, String refreshToken, long expiresInSeconds) {}

    /**
     * Événement poussé depuis un rendez-vous ou une réunion Atlas (heures en UTC). {@code remote}
     * sans {@code meetingUrl} : l'éditeur crée un lien Meet ou Teams. {@code attendees} : les
     * adresses invitées (le client, sur le choix de l'agent), vide sinon.
     */
    record Event(
            String title,
            String description,
            String location,
            Instant start,
            Instant end,
            boolean remote,
            String meetingUrl,
            List<String> attendees) {

        public Event(
                String title, String description, String location, Instant start, Instant end) {
            this(title, description, location, start, end, false, null, List.of());
        }

        /** L'éditeur doit créer le lien de visioconférence. */
        public boolean wantsConference() {
            return remote && meetingUrl == null;
        }
    }

    /**
     * Ce que l'éditeur a enregistré : identifiant, version (etag Google, changeKey Microsoft) et
     * lien de visioconférence quand il en a créé un.
     */
    record Pushed(String id, String version, String meetingUrl) {}

    /** Événement relu dans l'agenda ; {@code cancelled} : supprimé par le membre. */
    record Remote(
            String version, Instant start, Instant end, boolean cancelled, String meetingUrl) {}

    /** Un agenda du compte où Atlas peut écrire. {@code id} nul : l'agenda principal. */
    record Choice(String id, String name, boolean primary) {}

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
        private final int status;

        public ProviderException(String message) {
            this(message, null);
        }

        public ProviderException(String message, java.time.Duration retryAfter) {
            this(message, retryAfter, 0);
        }

        public ProviderException(String message, java.time.Duration retryAfter, int status) {
            super(message);
            this.retryAfter = retryAfter;
            this.status = status;
        }

        public java.time.Duration retryAfter() {
            return retryAfter;
        }

        /** Code HTTP de la réponse refusée, 0 sans réponse. */
        public int status() {
            return status;
        }
    }

    String id();

    /** Identifiants OAuth de la plateforme présents : la connexion peut être proposée. */
    boolean configured();

    String authorizationUrl(String state, String redirectUri);

    Tokens exchange(String code, String redirectUri);

    Tokens refresh(String refreshToken);

    String accountEmail(String accessToken);

    /** {@code calendarId} nul : l'agenda principal du compte. */
    Pushed createEvent(String accessToken, String calendarId, Event event);

    /** Événement supprimé de l'agenda : {@code ProviderException("EVENT_GONE")}. */
    Pushed updateEvent(String accessToken, String calendarId, String eventId, Event event);

    void deleteEvent(String accessToken, String calendarId, String eventId);

    /** Relit un événement créé par Atlas ; vide quand il n'existe plus. */
    java.util.Optional<Remote> event(String accessToken, String calendarId, String eventId);

    /** Agendas du compte où l'on peut écrire, le principal en premier. */
    List<Choice> calendars(String accessToken);

    List<Interval> busy(String accessToken, Instant from, Instant to);
}
