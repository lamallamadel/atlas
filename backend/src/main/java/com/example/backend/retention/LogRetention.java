package com.example.backend.retention;

import java.sql.Date;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Efface chaque nuit les journaux de plus de 24 mois, toutes agences confondues.
 *
 * <p>Jamais une preuve (historique des consentements, audit des documents) ni une donnée de
 * travail. Les messages échangés avec les clients et le journal de l'équipe Atlas ne partent que si
 * leur durée est réglée sur le serveur ({@code atlas.retention.*-months}) : sans réglage, ils sont
 * gardés.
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
                    new Journal("agent_task", "created_at", false),
                    new Journal("webhook_delivery", "created_at", false),
                    new Journal("api_usage", "usage_date", true),
                    new Journal("ai_call_log", "created_at", false));

    static final List<Journal> CLIENT_MESSAGES =
            List.of(
                    new Journal("message", "timestamp", false),
                    new Journal("outbound_message", "created_at", false));

    static final Journal PLATFORM_JOURNAL = new Journal("platform_journal", "occurred_at", false);

    static final int MIN_MONTHS = 12;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final int batch;
    private final Map<Journal, Integer> durations = new LinkedHashMap<>();

    Clock clock = Clock.systemUTC();

    @Autowired
    public LogRetention(
            JdbcTemplate jdbc,
            TransactionTemplate tx,
            @Value("${atlas.retention.client-messages-months:0}") int messageMonths,
            @Value("${atlas.retention.platform-journal-months:0}") int platformMonths) {
        this(jdbc, tx, BATCH, messageMonths, platformMonths);
    }

    LogRetention(
            JdbcTemplate jdbc,
            TransactionTemplate tx,
            int batch,
            int messageMonths,
            int platformMonths) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.batch = batch;
        JOURNALS.forEach(j -> durations.put(j, MONTHS));
        CLIENT_MESSAGES.forEach(j -> optional(j, messageMonths));
        optional(PLATFORM_JOURNAL, platformMonths);
    }

    /** Une durée trop courte est une faute de frappe : le serveur refuse de démarrer. */
    private void optional(Journal journal, int months) {
        if (months == 0) {
            return;
        }
        if (months < MIN_MONTHS) {
            throw new IllegalArgumentException(
                    "atlas.retention : 0 (tout garder) ou au moins " + MIN_MONTHS + " mois");
        }
        durations.put(journal, months);
    }

    /** Rend le nombre de lignes effacées par table ; une table en échec n'arrête pas les autres. */
    @Scheduled(cron = "${atlas.retention.cron:0 50 3 * * *}")
    public Map<String, Integer> purge() {
        Map<String, Integer> removed = new LinkedHashMap<>();
        durations.forEach(
                (journal, months) -> {
                    try {
                        removed.put(
                                journal.table(),
                                purge(journal, OffsetDateTime.now(clock).minusMonths(months)));
                    } catch (RuntimeException e) {
                        log.error("Purge du journal {} en échec", journal.table(), e);
                    }
                });
        if (removed.values().stream().anyMatch(n -> n > 0)) {
            log.info("Lignes trop anciennes effacées : {}", removed);
        }
        return removed;
    }

    private int purge(Journal journal, OffsetDateTime before) {
        // Noms venus de la liste ci-dessus, jamais d'une saisie.
        String sql =
                "DELETE FROM %1$s WHERE id IN (SELECT id FROM %1$s WHERE %2$s < ? ORDER BY %2$s LIMIT %3$d)"
                        .formatted(journal.table(), journal.dateColumn(), batch);
        Object limit = journal.day() ? Date.valueOf(before.toLocalDate()) : before;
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
