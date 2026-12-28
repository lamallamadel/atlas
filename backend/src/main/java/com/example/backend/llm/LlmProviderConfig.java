package com.example.backend.llm;

import com.example.backend.ai.AiSettings;
import com.example.backend.entity.BaseEntity;
import com.example.backend.util.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Fournisseur du modèle d'une agence, ou de la plateforme (lignes {@code PLATFORM} et {@code
 * PLATFORM-EU}).
 * Sans {@code @Filter} : la ligne plateforme n'appartient à aucune agence ; les services lisent
 * par {@code orgId} explicite. La clé est chiffrée et jamais renvoyée.
 */
@Entity
@Table(name = "llm_provider_config")
public class LlmProviderConfig extends BaseEntity {

    public static final String PLATFORM_ORG = "PLATFORM";

    /** Fournisseur d'Atlas pour les agences qui ont choisi l'Europe. */
    public static final String PLATFORM_EUROPE = "PLATFORM-EU";

    static String platformOf(AiSettings.Region region) {
        return region == AiSettings.Region.EUROPE ? PLATFORM_EUROPE : PLATFORM_ORG;
    }

    static boolean isPlatform(String orgId) {
        return PLATFORM_ORG.equals(orgId) || PLATFORM_EUROPE.equals(orgId);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private LlmProvider provider;

    @Column(name = "model", nullable = false, length = 120)
    private String model;

    @Column(name = "base_url", length = 500)
    private String baseUrl;

    @Column(name = "api_key_encrypted", nullable = false, columnDefinition = "TEXT")
    @Convert(converter = EncryptedStringConverter.class)
    private String apiKey;

    @Column(name = "verified_at", nullable = false)
    private LocalDateTime verifiedAt;

    /** Accord de l'agence pour l'envoi de ses données au fournisseur (SF-29 § 10). */
    @Column(name = "transfer_accepted_at")
    private LocalDateTime transferAcceptedAt;

    public LocalDateTime getTransferAcceptedAt() {
        return transferAcceptedAt;
    }

    public void setTransferAcceptedAt(LocalDateTime v) {
        this.transferAcceptedAt = v;
    }

    /** Dernière alerte « clé en échec » envoyée aux administrateurs. */
    @Column(name = "alerted_at")
    private LocalDateTime alertedAt;

    public LocalDateTime getAlertedAt() {
        return alertedAt;
    }

    public void setAlertedAt(LocalDateTime v) {
        this.alertedAt = v;
    }

    public Long getId() {
        return id;
    }

    public LlmProvider getProvider() {
        return provider;
    }

    public void setProvider(LlmProvider v) {
        this.provider = v;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String v) {
        this.model = v;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String v) {
        this.baseUrl = v;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String v) {
        this.apiKey = v;
    }

    public LocalDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(LocalDateTime v) {
        this.verifiedAt = v;
    }
}
