package com.example.backend.retention;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Efface chaque nuit les journaux de plus de 24 mois, toutes agences confondues.
 *
 * <p>Seulement des journaux : ni preuve (historique des consentements, audit des documents), ni
 * échange avec un client (messages), ni donnée de travail. Une table n'entre ici qu'après une
 * décision sur sa durée.
 */
@Component
public class LogRetention {

    private static final Logger log = LoggerFactory.getLogger(LogRetention.class);

    static final int MONTHS = 24;

    /** Lignes effacées par transaction : une grosse purge ne bloque pas la table. */
    static final int BATCH = 5_000;

    /** Table et colonne qui date la ligne ; {@code day} pour une colonne sans heure. */
    record Journal(String table, String dateColumn, boolean day) {}

    static final List<Journal> JOURNALS =
            List.of(
                    new Journal("audit_event", "created_at", false),
                    new Journal("notification", "created_at", false),
                    new Journal("outbound_attempt", "created_at", false),
                    new Journal("webhook_delivery", "created_at", false),
                    new Journal("api_usage", "usage_date", true));

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final int batch;

    /** Les dates sont en UTC dans la base ({@code hibernate.jdbc.time_zone}). */
    Clock clock = Clock.systemUTC();

    @Autowired
    public LogRetention(JdbcTemplate jdbc, TransactionTemplate tx) {
        this(jdbc, tx, BATCH);
    }

    LogRetention(JdbcTemplate jdbc, TransactionTemplate tx, int batch) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.batch = batch;
    }

    /** Rend le nombre de lignes effacées par table ; une table en échec n'arrête pas les autres. */
    @Scheduled(cron = "${atlas.retention.cron:0 50 3 * * *}")
    public Map<String, Integer> purge() {
        LocalDateTime before = LocalDateTime.now(clock).minusMonths(MONTHS);
        Map<String, Integer> removed = new LinkedHashMap<>();
        for (Journal journal : JOURNALS) {
            try {
                removed.put(journal.table(), purge(journal, before));
            } catch (RuntimeException e) {
                log.error("Purge du journal {} en échec", journal.table(), e);
            }
        }
        if (removed.values().stream().anyMatch(n -> n > 0)) {
            log.info("Journaux de plus de {} mois effacés : {}", MONTHS, removed);
        }
        return removed;
    }

    private int purge(Journal journal, LocalDateTime before) {
        // Noms venus de la liste ci-dessus, jamais d'une saisie.
        String sql =
                "DELETE FROM %1$s WHERE id IN (SELECT id FROM %1$s WHERE %2$s < ? ORDER BY %2$s LIMIT %3$d)"
                        .formatted(journal.table(), journal.dateColumn(), batch);
        Object limit =
                journal.day() ? Date.valueOf(before.toLocalDate()) : Timestamp.valueOf(before);
        int total = 0;
        int last;
        do {
            Integer n = tx.execute(s -> jdbc.update(sql, limit));
            last = n == null ? 0 : n;
            total += last;
        } while (last == batch);
        return total;
    }
}
