package com.example.backend.integrations.connections;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Tenu par l'équipe Atlas, pour toutes les agences : application suspendue (EX-INT-016) ou en
 * accès anticipé, réservée aux testeurs (EX-INT-015). Sans ligne : ouverte à tous.
 */
@Entity
@Table(name = "integration_app_status")
public class IntegrationAppStatus {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private IntegrationProvider provider;

    @Enumerated(EnumType.STRING)
    @Column(name = "product", nullable = false, length = 20)
    private IntegrationProduct product;

    @Column(name = "suspended", nullable = false)
    private boolean suspended;

    @Column(name = "suspended_at")
    private LocalDateTime suspendedAt;

    @Column(name = "early_access", nullable = false)
    private boolean earlyAccess;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "updated_by")
    private String updatedBy;

    protected IntegrationAppStatus() {}

    public IntegrationAppStatus(IntegrationProvider provider, IntegrationProduct product) {
        this.provider = provider;
        this.product = product;
    }

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }

    public void suspend(boolean on, String by, LocalDateTime now) {
        suspended = on;
        suspendedAt = on ? now : null;
        updatedBy = by;
    }

    public Long getId() {
        return id;
    }

    public IntegrationProvider getProvider() {
        return provider;
    }

    public IntegrationProduct getProduct() {
        return product;
    }

    public boolean isSuspended() {
        return suspended;
    }

    public LocalDateTime getSuspendedAt() {
        return suspendedAt;
    }

    public boolean isEarlyAccess() {
        return earlyAccess;
    }

    public void setEarlyAccess(boolean earlyAccess, String by) {
        this.earlyAccess = earlyAccess;
        this.updatedBy = by;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }
}
