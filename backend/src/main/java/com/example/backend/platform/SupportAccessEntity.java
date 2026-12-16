package com.example.backend.platform;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Accès d'une personne de l'équipe Atlas à une agence : motif, début, fin. */
@Entity
@Table(name = "platform_support_access")
public class SupportAccessEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private String actorId;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "reason", nullable = false, updatable = false, length = 500)
    private String reason;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private LocalDateTime openedAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private LocalDateTime expiresAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    protected SupportAccessEntity() {}

    SupportAccessEntity(
            String actorId,
            String orgId,
            String reason,
            LocalDateTime openedAt,
            LocalDateTime expiresAt) {
        this.actorId = actorId;
        this.orgId = orgId;
        this.reason = reason;
        this.openedAt = openedAt;
        this.expiresAt = expiresAt;
    }

    void close(LocalDateTime at) {
        this.closedAt = at;
    }

    String getOrgId() {
        return orgId;
    }

    LocalDateTime getOpenedAt() {
        return openedAt;
    }

    LocalDateTime getExpiresAt() {
        return expiresAt;
    }
}
