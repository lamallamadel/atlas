package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.hibernate.annotations.Filter;

/**
 * Opération à envoyer au logiciel comptable (EX-CPT-013). La clé d'idempotence, unique par
 * connexion, empêche de mettre deux fois la même opération en file ; la référence Atlas, cherchée
 * avant toute création, empêche de créer deux fois le même document (R-CPT-04).
 */
@Entity
@Table(name = "accounting_outbox")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingOutbox extends BaseEntity {

    /** Délais entre les essais (R-CPT-06) : après le huitième échec, l'opération est en échec. */
    public static final List<Duration> DELAYS =
            List.of(
                    Duration.ofSeconds(30),
                    Duration.ofMinutes(2),
                    Duration.ofMinutes(10),
                    Duration.ofMinutes(30),
                    Duration.ofHours(2),
                    Duration.ofHours(6),
                    Duration.ofHours(12),
                    Duration.ofHours(24));

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private Long connectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation", nullable = false, length = 24, updatable = false)
    private OutboxOperation operation;

    /** Client facturé, demande ou règlement visé. */
    @Column(name = "subject_id", nullable = false, updatable = false)
    private Long subjectId;

    @Column(name = "idempotency_key", nullable = false, length = 120, updatable = false)
    private String idempotencyKey;

    @Column(name = "depends_on_id", updatable = false)
    private Long dependsOnId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private OutboxStatus status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "last_error_message", length = 500)
    private String lastErrorMessage;

    @Column(name = "synced_at")
    private LocalDateTime syncedAt;

    protected AccountingOutbox() {}

    public AccountingOutbox(
            String orgId,
            Long connectionId,
            OutboxOperation operation,
            Long subjectId,
            Long dependsOnId,
            LocalDateTime now) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.operation = operation;
        this.subjectId = subjectId;
        this.dependsOnId = dependsOnId;
        this.idempotencyKey = key(operation, subjectId);
        this.status = OutboxStatus.PENDING;
        this.nextAttemptAt = now;
    }

    public static String key(OutboxOperation operation, Long subjectId) {
        return operation.name() + ":" + subjectId;
    }

    public void synced(LocalDateTime now) {
        status = OutboxStatus.SYNCED;
        syncedAt = now;
        lastErrorCode = null;
        lastErrorMessage = null;
    }

    /** Refus métier : en revue, sans nouvel essai. */
    public void review(String code, String message) {
        status = OutboxStatus.MANUAL_REVIEW;
        lastErrorCode = code;
        lastErrorMessage = shorten(message);
    }

    /** Panne passagère : nouvel essai plus tard, ou échec après le huitième. */
    public void retryLater(String message, Duration askedDelay, LocalDateTime now) {
        attempts++;
        lastErrorCode = "UNAVAILABLE";
        lastErrorMessage = shorten(message);
        if (attempts >= DELAYS.size()) {
            status = OutboxStatus.FAILED;
            return;
        }
        Duration delay = DELAYS.get(attempts - 1);
        if (askedDelay != null && askedDelay.compareTo(delay) > 0) {
            delay = askedDelay;
        }
        status = OutboxStatus.PENDING;
        nextAttemptAt = now.plus(delay);
    }

    public void cancel() {
        status = OutboxStatus.CANCELLED;
    }

    /** Opération annulée puis redemandée : elle repart comme neuve, avec sa dépendance du jour. */
    public void requeue(Long dependsOnId, LocalDateTime now) {
        this.dependsOnId = dependsOnId;
        this.lastErrorCode = null;
        this.lastErrorMessage = null;
        restart(now);
    }

    /** Relancée depuis la revue : nouvel essai tout de suite, compteur remis à zéro. */
    public void restart(LocalDateTime now) {
        status = OutboxStatus.PENDING;
        attempts = 0;
        nextAttemptAt = now;
    }

    private static String shorten(String s) {
        if (s == null) {
            return null;
        }
        return s.length() > 500 ? s.substring(0, 499) + "…" : s;
    }

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public OutboxOperation getOperation() {
        return operation;
    }

    public Long getSubjectId() {
        return subjectId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Long getDependsOnId() {
        return dependsOnId;
    }

    public OutboxStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }

    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    public LocalDateTime getSyncedAt() {
        return syncedAt;
    }
}
