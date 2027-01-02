package com.example.backend.followup;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Set;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;

/**
 * Plan de suivi d'un dossier (SF-33, UC-AGT4) : une suite datée de messages que l'agent IA « Suivi
 * des leads » propose quand le client ne répond plus. Rien ne part tant qu'un membre n'a pas validé
 * le plan entier (EX-AGT-061).
 */
@Entity
@Table(name = "follow_up_plan")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class FollowUpPlan extends BaseEntity {

    public static final String PROPOSED = "PROPOSED";
    public static final String ACTIVE = "ACTIVE";
    public static final String PAUSED = "PAUSED";
    public static final String STOPPED = "STOPPED";
    public static final String DONE = "DONE";
    public static final String DISMISSED = "DISMISSED";

    /** Un dossier n'a qu'un plan dans l'un de ces états (EX-AGT-060). */
    public static final Set<String> OPEN = Set.of(PROPOSED, ACTIVE, PAUSED);

    /** Écarté par un membre avant toute validation. */
    public static final String BY_MEMBER = "MEMBER";

    /** Le dossier a été clos ou archivé. */
    public static final String CASE_CLOSED = "CASE_CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "status", nullable = false, length = 16)
    private String status = PROPOSED;

    @Column(name = "language", nullable = false, length = 8)
    private String language;

    @Column(name = "silent_since", nullable = false)
    private LocalDateTime silentSince;

    @Column(name = "validated_by")
    private String validatedBy;

    @Column(name = "validated_at")
    private LocalDateTime validatedAt;

    @Column(name = "stop_reason", length = 32)
    private String stopReason;

    @Column(name = "stopped_by")
    private String stoppedBy;

    @Column(name = "stopped_by_name")
    private String stoppedByName;

    @Column(name = "stopped_at")
    private LocalDateTime stoppedAt;

    @Column(name = "open_key", length = 120)
    private String openKey;

    static String openKey(String org, Long dossierId) {
        return org + ":" + dossierId;
    }

    /** Le plan quitte les états ouverts : un autre pourra être proposé plus tard. */
    void close(String status, String reason, String by, String byName, LocalDateTime now) {
        this.status = status;
        this.stopReason = reason;
        this.stoppedBy = by;
        this.stoppedByName = byName;
        this.stoppedAt = now;
        this.openKey = null;
        setUpdatedAt(now);
    }

    void activate(String by, LocalDateTime now) {
        status = ACTIVE;
        validatedAt = now;
        validatedBy = by;
        stopReason = null;
    }

    void pause(String reason) {
        status = PAUSED;
        stopReason = reason;
    }

    void resume() {
        status = ACTIVE;
        stopReason = null;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public String getStatus() {
        return status;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public LocalDateTime getSilentSince() {
        return silentSince;
    }

    public void setSilentSince(LocalDateTime silentSince) {
        this.silentSince = silentSince;
    }

    public String getValidatedBy() {
        return validatedBy;
    }

    public LocalDateTime getValidatedAt() {
        return validatedAt;
    }

    public String getStopReason() {
        return stopReason;
    }

    public String getStoppedBy() {
        return stoppedBy;
    }

    public String getStoppedByName() {
        return stoppedByName;
    }

    public LocalDateTime getStoppedAt() {
        return stoppedAt;
    }

    public String getOpenKey() {
        return openKey;
    }

    public void setOpenKey(String openKey) {
        this.openKey = openKey;
    }
}
