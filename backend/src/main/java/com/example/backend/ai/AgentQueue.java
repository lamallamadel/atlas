package com.example.backend.ai;

import com.example.backend.util.DbTime;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * File des travaux d'arrière-plan de l'IA (SF-27, A11). Un travail est pris par un {@code UPDATE}
 * conditionnel : deux exécutions simultanées ne peuvent pas le prendre toutes les deux, et un bail
 * expiré (serveur arrêté en route) le rend disponible.
 */
@Component
public class AgentQueue {

    public enum Kind {
        READ_CRITERIA,
        DRAFT_FOLLOW_UP
    }

    public record Task(long id, String orgId, long dossierId, Kind kind, int attempts) {}

    static final int MAX_ATTEMPTS = 3;
    private static final Duration LEASE = Duration.ofMinutes(10);
    private static final int BATCH = 50;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final int dailyCalls;

    public AgentQueue(
            JdbcTemplate jdbc,
            PlatformTransactionManager transactions,
            @Value("${atlas.ai.queue.daily-calls:50}") int dailyCalls) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.dailyCalls = dailyCalls;
    }

    /** Sans effet si le même travail attend déjà : les messages rapprochés n'en font qu'un. */
    public void add(String org, long dossierId, Kind kind, LocalDateTime due) {
        try {
            tx.executeWithoutResult(
                    s ->
                            jdbc.update(
                                    "INSERT INTO agent_task (org_id, dossier_id, kind, status,"
                                            + " due_at, priority, attempts, open_key, created_at,"
                                            + " updated_at) VALUES (?, ?, ?, 'PENDING', ?, ?, 0, ?,"
                                            + " ?, ?)",
                                    org,
                                    dossierId,
                                    kind.name(),
                                    DbTime.toDb(due),
                                    kind == Kind.READ_CRITERIA ? 1 : 2,
                                    kind + "|" + dossierId,
                                    DbTime.toDb(LocalDateTime.now()),
                                    DbTime.toDb(LocalDateTime.now())));
        } catch (DataIntegrityViolationException e) {
            // Déjà en attente, ou dossier disparu entre-temps.
        }
    }

    public List<Long> due(LocalDateTime now) {
        return jdbc.queryForList(
                "SELECT id FROM agent_task WHERE (status = 'PENDING' AND due_at <= ?) OR (status ="
                        + " 'RUNNING' AND leased_until < ?) ORDER BY priority, due_at LIMIT "
                        + BATCH,
                Long.class,
                DbTime.toDb(now),
                DbTime.toDb(now));
    }

    /** Prend le travail, ou {@code null} si une autre exécution l'a déjà. */
    public Task lease(long id, LocalDateTime now) {
        Integer taken =
                tx.execute(
                        s ->
                                jdbc.update(
                                        "UPDATE agent_task SET status = 'RUNNING', leased_until ="
                                                + " ?, attempts = attempts + 1, open_key = NULL,"
                                                + " updated_at = ? WHERE id = ? AND ((status ="
                                                + " 'PENDING' AND due_at <= ?) OR (status ="
                                                + " 'RUNNING' AND leased_until < ?))",
                                        DbTime.toDb(now.plus(LEASE)),
                                        DbTime.toDb(now),
                                        id,
                                        DbTime.toDb(now),
                                        DbTime.toDb(now)));
        if (taken == null || taken == 0) {
            return null;
        }
        return jdbc.queryForObject(
                "SELECT org_id, dossier_id, kind, attempts FROM agent_task WHERE id = ?",
                (rs, i) ->
                        new Task(
                                id,
                                rs.getString(1),
                                rs.getLong(2),
                                Kind.valueOf(rs.getString(3)),
                                rs.getInt(4)),
                id);
    }

    /**
     * Compte un appel au modèle dans le plafond du jour. Atteint : le travail est remis à demain
     * matin, et rien ne part.
     */
    public boolean reserveCall(Task t, LocalDateTime now) {
        return Boolean.TRUE.equals(
                tx.execute(
                        s -> {
                            // Deux serveurs ne dépassent pas le plafond ensemble.
                            jdbc.query(
                                    "SELECT id FROM organization WHERE org_id = ? FOR UPDATE",
                                    rs -> {},
                                    t.orgId());
                            Long used =
                                    jdbc.queryForObject(
                                            "SELECT COUNT(*) FROM agent_task WHERE org_id = ? AND"
                                                    + " called_at >= ? AND id <> ?",
                                            Long.class,
                                            t.orgId(),
                                            DbTime.toDb(now.toLocalDate().atStartOfDay()),
                                            t.id());
                            if (used != null && used >= dailyCalls) {
                                jdbc.update(
                                        "UPDATE agent_task SET status = 'PENDING', leased_until ="
                                            + " NULL, attempts = attempts - 1, due_at = ?, reason ="
                                            + " 'Plafond du jour atteint', updated_at = ? WHERE id"
                                            + " = ?",
                                        DbTime.toDb(
                                                now.toLocalDate().plusDays(1).atTime(7, 0)),
                                        DbTime.toDb(now),
                                        t.id());
                                return false;
                            }
                            jdbc.update(
                                    "UPDATE agent_task SET called_at = ? WHERE id = ?",
                                    DbTime.toDb(now),
                                    t.id());
                            return true;
                        }));
    }

    public void done(Task t, String reason) {
        finish(t, "DONE", reason, null);
    }

    /** Panne : 5 minutes, puis 30, puis abandon. */
    public void retry(Task t, String reason, LocalDateTime now) {
        if (t.attempts() >= MAX_ATTEMPTS) {
            finish(t, "FAILED", reason, null);
        } else {
            finish(t, "PENDING", reason, now.plusMinutes(t.attempts() == 1 ? 5 : 30));
        }
    }

    private void finish(Task t, String status, String reason, LocalDateTime due) {
        tx.executeWithoutResult(
                s ->
                        jdbc.update(
                                "UPDATE agent_task SET status = ?, reason = ?, leased_until = NULL,"
                                        + " due_at = COALESCE(?, due_at), updated_at = ? WHERE id ="
                                        + " ?",
                                status,
                                reason,
                                due == null ? null : DbTime.toDb(due),
                                DbTime.toDb(LocalDateTime.now()),
                                t.id()));
    }

    /** Dossier clos : plus rien à préparer. */
    public void drop(String org, long dossierId, String reason) {
        jdbc.update(
                "UPDATE agent_task SET status = 'DONE', open_key = NULL, reason = ?, updated_at = ?"
                        + " WHERE org_id = ? AND dossier_id = ? AND status = 'PENDING'",
                reason,
                DbTime.toDb(LocalDateTime.now()),
                org,
                dossierId);
    }
}
