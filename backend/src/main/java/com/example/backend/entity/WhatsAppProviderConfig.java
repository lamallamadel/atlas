package com.example.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

@Entity
@Table(name = "whatsapp_provider_config")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class WhatsAppProviderConfig extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    /** Jeton d'accès permanent Meta (utilisateur système), chiffré en base. */
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    @Column(name = "api_key_encrypted", nullable = false, columnDefinition = "text")
    private String apiKeyEncrypted;

    /** Jeton de vérification du webhook (« verify token »), généré par Atlas, chiffré en base. */
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    @Column(name = "api_secret_encrypted", nullable = false, columnDefinition = "text")
    private String apiSecretEncrypted;

    /** Clé secrète de l'application Meta : signe les webhooks reçus. Chiffrée en base. */
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    @Column(name = "webhook_secret_encrypted", nullable = false, columnDefinition = "text")
    private String webhookSecretEncrypted;

    /** Numéro tel que Meta l'a confirmé au dernier contrôle réussi. */
    @Column(name = "display_phone_number", length = 32)
    private String displayPhoneNumber;

    @Column(name = "verified_name", length = 255)
    private String verifiedName;

    @Column(name = "quality_rating", length = 16)
    private String qualityRating;

    @Column(name = "verified_at")
    private java.time.LocalDateTime verifiedAt;

    @Column(name = "phone_number_id", nullable = false, length = 255)
    private String phoneNumberId;

    @Column(name = "business_account_id", length = 255)
    private String businessAccountId;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    /**
     * Qui paie les messages : l'agence (ses comptes, hors quota) ou Atlas (quota du palier). Posé
     * par l'équipe Atlas quand elle branche l'agence sur un compte d'Atlas.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "billing_mode", nullable = false, length = 16)
    private com.example.backend.messagequota.MessageBillingMode billingMode =
            com.example.backend.messagequota.MessageBillingMode.AGENCY;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getApiKeyEncrypted() {
        return apiKeyEncrypted;
    }

    public void setApiKeyEncrypted(String apiKeyEncrypted) {
        this.apiKeyEncrypted = apiKeyEncrypted;
    }

    public String getApiSecretEncrypted() {
        return apiSecretEncrypted;
    }

    public void setApiSecretEncrypted(String apiSecretEncrypted) {
        this.apiSecretEncrypted = apiSecretEncrypted;
    }

    public String getWebhookSecretEncrypted() {
        return webhookSecretEncrypted;
    }

    public void setWebhookSecretEncrypted(String webhookSecretEncrypted) {
        this.webhookSecretEncrypted = webhookSecretEncrypted;
    }

    public String getPhoneNumberId() {
        return phoneNumberId;
    }

    public void setPhoneNumberId(String phoneNumberId) {
        this.phoneNumberId = phoneNumberId;
    }

    public String getBusinessAccountId() {
        return businessAccountId;
    }

    public void setBusinessAccountId(String businessAccountId) {
        this.businessAccountId = businessAccountId;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public Boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getDisplayPhoneNumber() {
        return displayPhoneNumber;
    }

    public void setDisplayPhoneNumber(String displayPhoneNumber) {
        this.displayPhoneNumber = displayPhoneNumber;
    }

    public String getVerifiedName() {
        return verifiedName;
    }

    public void setVerifiedName(String verifiedName) {
        this.verifiedName = verifiedName;
    }

    public String getQualityRating() {
        return qualityRating;
    }

    public void setQualityRating(String qualityRating) {
        this.qualityRating = qualityRating;
    }

    public java.time.LocalDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(java.time.LocalDateTime verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public com.example.backend.messagequota.MessageBillingMode getBillingMode() {
        return billingMode;
    }

    public void setBillingMode(com.example.backend.messagequota.MessageBillingMode billingMode) {
        this.billingMode = billingMode;
    }
}
