package com.example.backend.platform;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Une action de l'équipe Atlas : qui, quand, quoi, sur quelle organisation et pourquoi. */
@Entity
@Table(name = "platform_journal")
public class PlatformJournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private LocalDateTime occurredAt;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private String actorId;

    @Column(name = "actor_name", nullable = false, updatable = false)
    private String actorName;

    @Column(name = "action", nullable = false, updatable = false, length = 64)
    private String action;

    @Column(name = "org_id", updatable = false)
    private String orgId;

    @Column(name = "target", updatable = false)
    private String target;

    @Column(name = "reason", updatable = false, length = 500)
    private String reason;

    protected PlatformJournalEntry() {}

    PlatformJournalEntry(
            LocalDateTime occurredAt,
            String actorId,
            String actorName,
            String action,
            String orgId,
            String target,
            String reason) {
        this.occurredAt = occurredAt;
        this.actorId = actorId;
        this.actorName = actorName;
        this.action = action;
        this.orgId = orgId;
        this.target = target;
        this.reason = reason;
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getActorId() {
        return actorId;
    }

    public String getActorName() {
        return actorName;
    }

    public String getAction() {
        return action;
    }

    public String getOrgId() {
        return orgId;
    }

    public String getTarget() {
        return target;
    }

    public String getReason() {
        return reason;
    }
}
