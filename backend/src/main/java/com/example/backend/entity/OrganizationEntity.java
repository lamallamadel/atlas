package com.example.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Registre des organisations (ADR 0005). Pas de filtre {@code orgIdFilter} : c'est la table qui dit
 * ce qu'est une organisation, lue par la plateforme.
 */
@Entity
@Table(name = "organization")
public class OrganizationEntity {

    public static final String TYPE_AGENCY = "AGENCY";
    public static final String TYPE_OWNER = "OWNER";
    public static final String TYPE_PLATFORM = "PLATFORM";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, unique = true, length = 255)
    private String orgId;

    @Column(name = "org_type", nullable = false, length = 16)
    private String orgType;

    @Column(name = "display_name", length = 255)
    private String displayName;

    @Column(name = "verified", nullable = false)
    private boolean verified;

    /** Demande de vérification en cours ({@code PENDING}) ou refusée ({@code REJECTED}). */
    @Column(name = "verification_status", length = 16)
    private String verificationStatus;

    @Column(name = "verification_rc", length = 64)
    private String verificationRc;

    @Column(name = "verification_ice", length = 32)
    private String verificationIce;

    @Column(name = "verification_contact", length = 255)
    private String verificationContact;

    @Column(name = "verification_requested_at")
    private LocalDateTime verificationRequestedAt;

    @Column(name = "verification_note", length = 500)
    private String verificationNote;

    @Column(name = "owner_user_id", length = 255)
    private String ownerUserId;

    @Column(name = "owner_phone", length = 32, unique = true)
    private String ownerPhone;

    @Column(name = "terms_version", length = 32)
    private String termsVersion;

    @Column(name = "terms_accepted_at")
    private LocalDateTime termsAcceptedAt;

    /** Coordonnées de l'agence (Paramètres → Informations). */
    @Column(name = "address_line", length = 255)
    private String addressLine;

    @Column(name = "city", length = 120)
    private String city;

    @Column(name = "contact_phone", length = 32)
    private String contactPhone;

    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    @Column(name = "website", length = 255)
    private String website;

    /** Couleur principale de l'agence (#RRGGBB) ; null : celle d'Atlas. */
    @Column(name = "brand_color", length = 7)
    private String brandColor;

    /** Couleur d'accent de l'agence (#RRGGBB), boutons ; null : celle d'Atlas. */
    @Column(name = "accent_color", length = 7)
    private String accentColor;

    @Column(name = "logo_path", length = 500)
    private String logoPath;

    @Column(name = "logo_content_type", length = 64)
    private String logoContentType;

    /** Clé publique de l'adresse de la page agence (/agences/<nom>-<clé>), stable. */
    @Column(name = "public_key", length = 16, unique = true)
    private String publicKey;

    /** Suspendue par l'équipe Atlas depuis cette date (SF-26) ; vide = active. */
    @Column(name = "suspended_at")
    private LocalDateTime suspendedAt;

    /** Compte supprimé par son propriétaire à cette date (R-PROP-14) ; plus aucun accès. */
    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    /** Démo gagnée d'où l'agence a été créée (SF-04, EX-DEM-026) ; une agence par démo. */
    @Column(name = "demo_dossier_id", unique = true)
    private Long demoDossierId;

    /** Profil saisi dans la demande de démo, recopié à la création (SF-04, décision D5). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "demo_profile", columnDefinition = "jsonb")
    private Map<String, Object> demoProfile;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (publicKey == null) {
            publicKey = newPublicKey();
        }
        createdAt = LocalDateTime.now();
        updatedAt = createdAt;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    private static final String KEY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    /** 8 caractères sans ambiguïté de lecture (ni 0/o, ni 1/l/i). */
    public static String newPublicKey() {
        StringBuilder b = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            b.append(KEY_ALPHABET.charAt(RANDOM.nextInt(KEY_ALPHABET.length())));
        }
        return b.toString();
    }

    public String getPublicKey() {
        return publicKey;
    }

    public void setPublicKey(String publicKey) {
        this.publicKey = publicKey;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public Long getDemoDossierId() {
        return demoDossierId;
    }

    public void setDemoDossierId(Long demoDossierId) {
        this.demoDossierId = demoDossierId;
    }

    public Map<String, Object> getDemoProfile() {
        return demoProfile;
    }

    public void setDemoProfile(Map<String, Object> demoProfile) {
        this.demoProfile = demoProfile;
    }

    public LocalDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(LocalDateTime closedAt) {
        this.closedAt = closedAt;
    }

    public LocalDateTime getSuspendedAt() {
        return suspendedAt;
    }

    public void setSuspendedAt(LocalDateTime suspendedAt) {
        this.suspendedAt = suspendedAt;
    }

    public boolean isSuspended() {
        return suspendedAt != null;
    }

    public boolean isOwner() {
        return TYPE_OWNER.equals(orgType);
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public void setOrgId(String orgId) {
        this.orgId = orgId;
    }

    public String getOrgType() {
        return orgType;
    }

    public void setOrgType(String orgType) {
        this.orgType = orgType;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public boolean isVerified() {
        return verified;
    }

    public void setVerified(boolean verified) {
        this.verified = verified;
    }

    public String getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(String ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getOwnerPhone() {
        return ownerPhone;
    }

    public void setOwnerPhone(String ownerPhone) {
        this.ownerPhone = ownerPhone;
    }

    public String getTermsVersion() {
        return termsVersion;
    }

    public void setTermsVersion(String termsVersion) {
        this.termsVersion = termsVersion;
    }

    public LocalDateTime getTermsAcceptedAt() {
        return termsAcceptedAt;
    }

    public void setTermsAcceptedAt(LocalDateTime termsAcceptedAt) {
        this.termsAcceptedAt = termsAcceptedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public String getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(String verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public String getVerificationRc() {
        return verificationRc;
    }

    public void setVerificationRc(String verificationRc) {
        this.verificationRc = verificationRc;
    }

    public String getVerificationIce() {
        return verificationIce;
    }

    public void setVerificationIce(String verificationIce) {
        this.verificationIce = verificationIce;
    }

    public String getVerificationContact() {
        return verificationContact;
    }

    public void setVerificationContact(String verificationContact) {
        this.verificationContact = verificationContact;
    }

    public LocalDateTime getVerificationRequestedAt() {
        return verificationRequestedAt;
    }

    public void setVerificationRequestedAt(LocalDateTime verificationRequestedAt) {
        this.verificationRequestedAt = verificationRequestedAt;
    }

    public String getVerificationNote() {
        return verificationNote;
    }

    public void setVerificationNote(String verificationNote) {
        this.verificationNote = verificationNote;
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

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getBrandColor() {
        return brandColor;
    }

    public void setBrandColor(String brandColor) {
        this.brandColor = brandColor;
    }

    public String getAccentColor() {
        return accentColor;
    }

    public void setAccentColor(String accentColor) {
        this.accentColor = accentColor;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getLogoPath() {
        return logoPath;
    }

    public void setLogoPath(String logoPath) {
        this.logoPath = logoPath;
    }

    public String getLogoContentType() {
        return logoContentType;
    }

    public void setLogoContentType(String logoContentType) {
        this.logoContentType = logoContentType;
    }
}
