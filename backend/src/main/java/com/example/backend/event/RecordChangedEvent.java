package com.example.backend.event;

import java.util.Set;

/**
 * Un dossier, une annonce, un mandat ou un contact a changé (SF-27, A10). À écouter après le commit
 * ({@code @TransactionalEventListener}) : l'événement d'une transaction annulée ne compte pas.
 *
 * @param fields propriétés modifiées ; vide pour une création
 */
public record RecordChangedEvent(
        String orgId, Kind kind, Long id, boolean created, Set<String> fields) {

    public enum Kind {
        DOSSIER,
        ANNONCE,
        MANDATE,
        CONTACT
    }

    public boolean changed(String field) {
        return created || fields.contains(field);
    }
}
