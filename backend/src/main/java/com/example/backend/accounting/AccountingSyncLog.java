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
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Un échange avec le logiciel comptable (EX-CPT-019), en ajout seul : opération, issue et message
 * en français, jamais de clé ni de trace technique. Le message est effacé après 24 mois ; la ligne
 * reste.
 */
@Entity
@Table(name = "accounting_sync_log")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingSyncLog extends BaseEntity {

    /** Issue d'un essai. */
    public enum Outcome {
        SYNCED,
        RETRY,
        REVIEW,
        FAILED,
        /** Actions de la revue (EX-CPT-016). */
        RETRIED,
        LINKED,
        HANDLED,
        CANCELLED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "outbox_id", nullable = false, updatable = false)
    private Long outboxId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation", nullable = false, length = 24, updatable = false)
    private OutboxOperation operation;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 16, updatable = false)
    private Outcome outcome;

    @Column(name = "message", length = 500)
    private String message;

    @Column(name = "purged_at")
    private LocalDateTime purgedAt;

    protected AccountingSyncLog() {}

    public AccountingSyncLog(AccountingOutbox op, Outcome outcome, String message) {
        setOrgId(op.getOrgId());
        this.outboxId = op.getId();
        this.operation = op.getOperation();
        this.outcome = outcome;
        this.message =
                message == null || message.length() <= 500 ? message : message.substring(0, 500);
    }

    public Long getOutboxId() {
        return outboxId;
    }

    public OutboxOperation getOperation() {
        return operation;
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public String getMessage() {
        return message;
    }
}
