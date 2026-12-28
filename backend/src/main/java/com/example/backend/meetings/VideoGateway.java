package com.example.backend.meetings;

import java.util.Set;

/**
 * Serveur de visio (ADR 0016). Hors {@link #ready}, une panne ou plus de 5 secondes d'attente lève
 * {@link VideoUnavailableException} ; une salle ou une personne absente n'est pas une erreur.
 */
public interface VideoGateway {

    /** Réglé et utilisable, ou non ; n'appelle pas le serveur. */
    boolean ready();

    /** Sans effet si la salle est déjà ouverte. */
    void createRoom(String roomKey);

    void deleteRoom(String roomKey);

    void removeParticipant(String roomKey, Long participantId);

    void muteMicrophone(String roomKey, Long participantId);

    Set<String> liveRooms();

    /** Numéros des participants présents dans la salle. */
    Set<Long> people(String roomKey);
}
