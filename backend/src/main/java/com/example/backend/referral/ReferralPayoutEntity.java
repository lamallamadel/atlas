package com.example.backend.referral;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Versement trimestriel des primes d'un partenaire, contre sa facture ; le virement part hors de l'application. */
@Entity
@Table(name = "referral_payout")
public class ReferralPayoutEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "partner_id")
    private Long partnerId;

    @Column(name = "quarter")
    private String quarter;

    @Column(name = "total_ht_cents")
    private long totalHtCents;

    @Column(name = "tva_cents")
    private long tvaCents;

    @Column(name = "invoice_reference")
    private String invoiceReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private Referral.PayoutStatus status;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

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

    public String getQuarter() {
        return quarter;
    }

    public void setQuarter(String quarter) {
        this.quarter = quarter;
    }

    public long getTotalHtCents() {
        return totalHtCents;
    }

    public void setTotalHtCents(long totalHtCents) {
        this.totalHtCents = totalHtCents;
    }

    public long getTvaCents() {
        return tvaCents;
    }

    public void setTvaCents(long tvaCents) {
        this.tvaCents = tvaCents;
    }

    public String getInvoiceReference() {
        return invoiceReference;
    }

    public void setInvoiceReference(String invoiceReference) {
        this.invoiceReference = invoiceReference;
    }

    public Referral.PayoutStatus getStatus() {
        return status;
    }

    public void setStatus(Referral.PayoutStatus status) {
        this.status = status;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(LocalDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
