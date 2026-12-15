package com.example.backend.referral;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.time.LocalDate;

/** Qui recommande Atlas : une agence cliente ou un partenaire (SF-14). */
@Entity
@Table(name = "referral_partner")
public class ReferralPartnerEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "type")
    private Referral.PartnerType type;

    @Column(name = "org_id")
    private String orgId;

    @Column(name = "company_name")
    private String companyName;

    @Enumerated(EnumType.STRING)
    @Column(name = "legal_status")
    private Referral.LegalStatus legalStatus;

    @Column(name = "ice")
    private String ice;

    @Column(name = "rc")
    private String rc;

    @Column(name = "contact_name")
    private String contactName;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone")
    private String contactPhone;

    @Column(name = "city")
    private String city;

    @Column(name = "pitch")
    private String pitch;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private Referral.PartnerStatus status;

    @Column(name = "status_reason")
    private String statusReason;

    @Column(name = "contract_date")
    private LocalDate contractDate;

    @Column(name = "consent_text")
    private String consentText;

    @Column(name = "consent_at")
    private LocalDateTime consentAt;

    @Column(name = "show_name")
    private boolean showName;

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

    public Referral.PartnerType getType() {
        return type;
    }

    public void setType(Referral.PartnerType type) {
        this.type = type;
    }

    public String getOrgId() {
        return orgId;
    }

    public void setOrgId(String orgId) {
        this.orgId = orgId;
    }

    public String getCompanyName() {
        return companyName;
    }

    public void setCompanyName(String companyName) {
        this.companyName = companyName;
    }

    public Referral.LegalStatus getLegalStatus() {
        return legalStatus;
    }

    public void setLegalStatus(Referral.LegalStatus legalStatus) {
        this.legalStatus = legalStatus;
    }

    public String getIce() {
        return ice;
    }

    public void setIce(String ice) {
        this.ice = ice;
    }

    public String getRc() {
        return rc;
    }

    public void setRc(String rc) {
        this.rc = rc;
    }

    public String getContactName() {
        return contactName;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getPitch() {
        return pitch;
    }

    public void setPitch(String pitch) {
        this.pitch = pitch;
    }

    public Referral.PartnerStatus getStatus() {
        return status;
    }

    public void setStatus(Referral.PartnerStatus status) {
        this.status = status;
    }

    public String getStatusReason() {
        return statusReason;
    }

    public void setStatusReason(String statusReason) {
        this.statusReason = statusReason;
    }

    public LocalDate getContractDate() {
        return contractDate;
    }

    public void setContractDate(LocalDate contractDate) {
        this.contractDate = contractDate;
    }

    public String getConsentText() {
        return consentText;
    }

    public void setConsentText(String consentText) {
        this.consentText = consentText;
    }

    public LocalDateTime getConsentAt() {
        return consentAt;
    }

    public void setConsentAt(LocalDateTime consentAt) {
        this.consentAt = consentAt;
    }

    public boolean isShowName() {
        return showName;
    }

    public void setShowName(boolean showName) {
        this.showName = showName;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
