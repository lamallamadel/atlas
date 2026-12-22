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
 * Écart entre une facture d'Atlas et ce que le logiciel en dit (EX-CPT-018). Atlas le signale et
 * ne corrige rien (R-CPT-10) : l'agence décide, puis le marque traité.
 */
@Entity
@Table(name = "accounting_recon_finding")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingReconFinding extends BaseEntity {

    /** Nature de l'écart. */
    public enum Kind {
        /** La facture n'existe plus dans le logiciel. */
        MISSING,
        /** Annulée ou remise en brouillon dans le logiciel. */
        NOT_POSTED,
        /** Montant TTC différent. */
        AMOUNT_CHANGED,
        /** Reste dû différent de celui d'Atlas (règlement saisi dans le logiciel seul…). */
        RESIDUAL_MISMATCH
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private Long connectionId;

    @Column(name = "request_id", nullable = false, updatable = false)
    private Long requestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 32, updatable = false)
    private Kind kind;

    @Column(name = "atlas_value", length = 120)
    private String atlasValue;

    @Column(name = "remote_value", length = 120)
    private String remoteValue;

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    @Column(name = "detected_at", nullable = false)
    private LocalDateTime detectedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolved_by")
    private String resolvedBy;

    @Column(name = "resolution", length = 500)
    private String resolution;

    protected AccountingReconFinding() {}

    public AccountingReconFinding(
            String orgId,
            Long connectionId,
            Long requestId,
            Kind kind,
            String atlasValue,
            String remoteValue,
            String message,
            LocalDateTime now) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.requestId = requestId;
        this.kind = kind;
        this.atlasValue = atlasValue;
        this.remoteValue = remoteValue;
        this.message = message;
        this.detectedAt = now;
    }

    /** Mêmes valeurs observées : le constat reste ouvert, avec les dernières valeurs lues. */
    public void observe(String atlas, String remote, String text) {
        this.atlasValue = atlas;
        this.remoteValue = remote;
        this.message = text;
    }

    public void resolve(String by, String note, LocalDateTime at) {
        this.resolvedAt = at;
        this.resolvedBy = by;
        this.resolution = note;
    }

    public boolean open() {
        return resolvedAt == null;
    }

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public Long getRequestId() {
        return requestId;
    }

    public Kind getKind() {
        return kind;
    }

    public String getAtlasValue() {
        return atlasValue;
    }

    public String getRemoteValue() {
        return remoteValue;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getDetectedAt() {
        return detectedAt;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }

    public String getResolvedBy() {
        return resolvedBy;
    }

    public String getResolution() {
        return resolution;
    }
}
