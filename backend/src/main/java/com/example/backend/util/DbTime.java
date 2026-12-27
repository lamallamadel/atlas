package com.example.backend.util;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * Dates lues ou écrites en SQL direct. Les colonnes portent leur fuseau (V242) : l'instant ne dépend
 * plus de l'heure de la machine ni de celle de la session.
 */
public final class DbTime {

    private DbTime() {}

    public static OffsetDateTime toDb(LocalDateTime local) {
        return local.atZone(ZoneId.systemDefault()).toOffsetDateTime();
    }

    /** PostgreSQL rend un {@code Timestamp}, H2 un {@code OffsetDateTime}. */
    public static LocalDateTime fromDb(Object value) {
        return switch (value) {
            case null -> null;
            case Timestamp t -> t.toLocalDateTime();
            case OffsetDateTime o ->
                    o.atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            case java.time.Instant i -> LocalDateTime.ofInstant(i, ZoneId.systemDefault());
            case LocalDateTime l -> l;
            default -> throw new IllegalArgumentException("Date inattendue : " + value.getClass());
        };
    }
}
