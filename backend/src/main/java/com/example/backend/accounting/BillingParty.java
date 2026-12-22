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
import org.hibernate.annotations.Filter;

/**
 * Client facturé d'une agence (EX-CPT-006), réutilisable d'une demande à l'autre : nom légal,
 * adresse et, pour une entreprise, ICE (15 chiffres), IF, RC et tribunal du RC.
 */
@Entity
@Table(name = "billing_party")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class BillingParty extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private BillingPartyKind kind;

    @Column(name = "legal_name", nullable = false, length = 255)
    private String legalName;

    @Column(name = "address_line", length = 500)
    private String addressLine;

    @Column(name = "city", length = 120)
    private String city;

    @Column(name = "country", nullable = false, length = 2)
    private String country = "MA";

    /** Identifiant commun de l'entreprise : 15 chiffres. */
    @Column(name = "ice", length = 15)
    private String ice;

    /** Identifiant fiscal (IF). */
    @Column(name = "tax_id", length = 20)
    private String taxId;

    @Column(name = "rc_number", length = 40)
    private String rcNumber;

    @Column(name = "rc_court", length = 120)
    private String rcCourt;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "phone", length = 40)
    private String phone;

    public Long getId() {
        return id;
    }

    public BillingPartyKind getKind() {
        return kind;
    }

    public void setKind(BillingPartyKind kind) {
        this.kind = kind;
    }

    public String getLegalName() {
        return legalName;
    }

    public void setLegalName(String legalName) {
        this.legalName = legalName;
    }

    public String getAddressLine() {
        return addressLine;
    }

    public void setAddressLine(String addressLine) {
        this.addressLine = addressLine;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getIce() {
        return ice;
    }

    public void setIce(String ice) {
        this.ice = ice;
    }

    public String getTaxId() {
        return taxId;
    }

    public void setTaxId(String taxId) {
        this.taxId = taxId;
    }

    public String getRcNumber() {
        return rcNumber;
    }

    public void setRcNumber(String rcNumber) {
        this.rcNumber = rcNumber;
    }

    public String getRcCourt() {
        return rcCourt;
    }

    public void setRcCourt(String rcCourt) {
        this.rcCourt = rcCourt;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    /** Une entreprise doit avoir un ICE de 15 chiffres pour être facturée. */
    public boolean invoiceable() {
        return kind != BillingPartyKind.COMPANY || (ice != null && ice.matches("\\d{15}"));
    }
}
