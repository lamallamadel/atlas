package com.example.backend.referral;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Récompense d'une attribution validée : mois offert (avoir) ou prime de partenaire. */
@Entity
@Table(name = "referral_reward")
public class ReferralRewardEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attribution_id")
    private Long attributionId;

    @Column(name = "partner_id")
    private Long partnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type")
    private Referral.RewardType type;

    @Column(name = "amount_ht_cents")
    private long amountHtCents;

    @Column(name = "plan")
    private String plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private Referral.RewardStatus status;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "payout_id")
    private Long payoutId;

    @Column(name = "deducted_payout_id")
    private Long deductedPayoutId;

    @Column(name = "acquired_at")
    private LocalDateTime acquiredAt;

    @Column(name = "applied_at")
    private LocalDateTime appliedAt;

    @Column(name = "reason")
    private String reason;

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

    public Long getAttributionId() {
        return attributionId;
    }

    public void setAttributionId(Long attributionId) {
        this.attributionId = attributionId;
    }

    public Long getPartnerId() {
        return partnerId;
    }

    public void setPartnerId(Long partnerId) {
        this.partnerId = partnerId;
    }

    public Referral.RewardType getType() {
        return type;
    }

    public void setType(Referral.RewardType type) {
        this.type = type;
    }

    public long getAmountHtCents() {
        return amountHtCents;
    }

    public void setAmountHtCents(long amountHtCents) {
        this.amountHtCents = amountHtCents;
    }

    public String getPlan() {
        return plan;
    }

    public void setPlan(String plan) {
        this.plan = plan;
    }

    public Referral.RewardStatus getStatus() {
        return status;
    }

    public void setStatus(Referral.RewardStatus status) {
        this.status = status;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(Long invoiceId) {
        this.invoiceId = invoiceId;
    }

    public Long getPayoutId() {
        return payoutId;
    }

    public void setPayoutId(Long payoutId) {
        this.payoutId = payoutId;
    }

    public Long getDeductedPayoutId() {
        return deductedPayoutId;
    }

    public void setDeductedPayoutId(Long deductedPayoutId) {
        this.deductedPayoutId = deductedPayoutId;
    }

    public LocalDateTime getAcquiredAt() {
        return acquiredAt;
    }

    public void setAcquiredAt(LocalDateTime acquiredAt) {
        this.acquiredAt = acquiredAt;
    }

    public LocalDateTime getAppliedAt() {
        return appliedAt;
    }

    public void setAppliedAt(LocalDateTime appliedAt) {
        this.appliedAt = appliedAt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
