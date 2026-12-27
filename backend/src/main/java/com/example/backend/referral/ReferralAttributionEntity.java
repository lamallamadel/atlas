package com.example.backend.referral;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Formula;

/** Lien entre un recommandant et une demande de démo, puis l'agence créée (SF-14). */
@Entity
@Table(name = "referral_attribution")
public class ReferralAttributionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partner_id")
    private Long partnerId;

    @Column(name = "code_id")
    private Long codeId;

    @Column(name = "dossier_id")
    private Long dossierId;

    @Column(name = "referred_org_id")
    private String referredOrgId;

    /** Nom, e-mail et téléphone : lus sur la demande de démo, sinon sur l'agence parrainée. */
    @Formula(
            "(CASE WHEN dossier_id IS NOT NULL THEN (SELECT l.name FROM dossier d JOIN lead l ON"
                    + " l.id = d.lead_id WHERE d.id = dossier_id) ELSE (SELECT o.display_name FROM"
                    + " organization o WHERE o.org_id = referred_org_id) END)")
    private String leadName;

    @Formula(
            "(CASE WHEN dossier_id IS NOT NULL THEN (SELECT l.email FROM dossier d JOIN lead l ON"
                    + " l.id = d.lead_id WHERE d.id = dossier_id) ELSE (SELECT o.contact_email FROM"
                    + " organization o WHERE o.org_id = referred_org_id) END)")
    private String leadEmail;

    @Formula(
            "(CASE WHEN dossier_id IS NOT NULL THEN (SELECT l.phone FROM dossier d JOIN lead l ON"
                    + " l.id = d.lead_id WHERE d.id = dossier_id) ELSE (SELECT o.contact_phone FROM"
                    + " organization o WHERE o.org_id = referred_org_id) END)")
    private String leadPhone;

    @Enumerated(EnumType.STRING)
    @Column(name = "source")
    private Referral.AttributionSource source;

    @Column(name = "first_click_at")
    private LocalDateTime firstClickAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private Referral.AttributionStatus status;

    @Column(name = "reason")
    private String reason;

    @Column(name = "proof")
    private String proof;

    @Column(name = "signals")
    private String signals;

    @Column(name = "paid_months")
    private int paidMonths;

    @Column(name = "annual_paid_at")
    private LocalDateTime annualPaidAt;

    @Column(name = "qualified_at")
    private LocalDateTime qualifiedAt;

    @Column(name = "validated_by")
    private String validatedBy;

    @Column(name = "validated_at")
    private LocalDateTime validatedAt;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getPartnerId() {
        return partnerId;
    }

    public void setPartnerId(Long partnerId) {
        this.partnerId = partnerId;
    }

    public Long getCodeId() {
        return codeId;
    }

    public void setCodeId(Long codeId) {
        this.codeId = codeId;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public String getReferredOrgId() {
        return referredOrgId;
    }

    public void setReferredOrgId(String referredOrgId) {
        this.referredOrgId = referredOrgId;
    }

    public String getLeadName() {
        return leadName;
    }

    public void setLeadName(String leadName) {
        this.leadName = leadName;
    }

    public String getLeadEmail() {
        return leadEmail;
    }

    public void setLeadEmail(String leadEmail) {
        this.leadEmail = leadEmail;
    }

    public String getLeadPhone() {
        return leadPhone;
    }

    public void setLeadPhone(String leadPhone) {
        this.leadPhone = leadPhone;
    }

    public Referral.AttributionSource getSource() {
        return source;
    }

    public void setSource(Referral.AttributionSource source) {
        this.source = source;
    }

    public LocalDateTime getFirstClickAt() {
        return firstClickAt;
    }

    public void setFirstClickAt(LocalDateTime firstClickAt) {
        this.firstClickAt = firstClickAt;
    }

    public Referral.AttributionStatus getStatus() {
        return status;
    }

    public void setStatus(Referral.AttributionStatus status) {
        this.status = status;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getProof() {
        return proof;
    }

    public void setProof(String proof) {
        this.proof = proof;
    }

    public String getSignals() {
        return signals;
    }

    public void setSignals(String signals) {
        this.signals = signals;
    }

    public int getPaidMonths() {
        return paidMonths;
    }

    public void setPaidMonths(int paidMonths) {
        this.paidMonths = paidMonths;
    }

    public LocalDateTime getAnnualPaidAt() {
        return annualPaidAt;
    }

    public void setAnnualPaidAt(LocalDateTime annualPaidAt) {
        this.annualPaidAt = annualPaidAt;
    }

    public LocalDateTime getQualifiedAt() {
        return qualifiedAt;
    }

    public void setQualifiedAt(LocalDateTime qualifiedAt) {
        this.qualifiedAt = qualifiedAt;
    }

    public String getValidatedBy() {
        return validatedBy;
    }

    public void setValidatedBy(String validatedBy) {
        this.validatedBy = validatedBy;
    }

    public LocalDateTime getValidatedAt() {
        return validatedAt;
    }

    public void setValidatedAt(LocalDateTime validatedAt) {
        this.validatedAt = validatedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
