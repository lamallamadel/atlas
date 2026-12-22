package com.example.backend.assistant;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * Dates lues ou écrites en SQL direct, comme Hibernate les écrit ({@code hibernate.jdbc.time_zone:
 * UTC}) : l'heure de la machine est convertie en heure UTC en base, et l'inverse à la lecture.
 */
final class DbTime {

    private DbTime() {}

    static Timestamp toDb(LocalDateTime local) {
        return Timestamp.valueOf(
                local.atZone(ZoneId.systemDefault())
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime());
    }

    static LocalDateTime fromDb(Object value) {
        LocalDateTime utc =
                value instanceof Timestamp t ? t.toLocalDateTime() : (LocalDateTime) value;
        return utc.atZone(ZoneOffset.UTC)
                .withZoneSameInstant(ZoneId.systemDefault())
                .toLocalDateTime();
    }
}
