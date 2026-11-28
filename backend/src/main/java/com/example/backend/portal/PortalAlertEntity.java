package com.example.backend.portal;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Alerte du portail sans compte : numéro WhatsApp, critères et preuve du consentement. Objet de la
 * plateforme (pas d'organisation d'agence, donc pas de filtre d'organisation).
 */
@Entity
@Table(name = "portal_alert")
public class PortalAlertEntity {

    public static final String ACTIVE = "ACTIVE";
    public static final String STOPPED = "STOPPED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Jeton du lien de gestion envoyé avec chaque message (voir, arrêter). */
    @Column(name = "token", nullable = false, updatable = false, length = 36)
    private String token;

    @Column(name = "phone", nullable = false, length = 32)
    private String phone;

    @Column(name = "locale", nullable = false, length = 8)
    private String locale;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criteria", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> criteria;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    /** Texte exact accepté par la personne (preuve du consentement, loi 09-08). */
    @Column(name = "consent_text", nullable = false, length = 1000)
    private String consentText;

    @Column(name = "consent_at", nullable = false)
    private LocalDateTime consentAt;

    /** Dernière annonce déjà signalée : seules les suivantes déclenchent un message. */
    @Column(name = "last_annonce_id")
    private Long lastAnnonceId;

    @Column(name = "last_sent_at")
    private LocalDateTime lastSentAt;

    @Column(name = "sent_count", nullable = false)
    private int sentCount;

    @Column(name = "stopped_at")
    private LocalDateTime stoppedAt;

    /** {@code LINK} (lien de gestion), {@code STOP} (réponse WhatsApp). */
    @Column(name = "stop_reason", length = 32)
    private String stopReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getLocale() {
        return locale;
    }

    public void setLocale(String locale) {
        this.locale = locale;
    }

    public Map<String, Object> getCriteria() {
        return criteria;
    }

    public void setCriteria(Map<String, Object> criteria) {
        this.criteria = criteria;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public Long getLastAnnonceId() {
        return lastAnnonceId;
    }

    public void setLastAnnonceId(Long lastAnnonceId) {
        this.lastAnnonceId = lastAnnonceId;
    }

    public LocalDateTime getLastSentAt() {
        return lastSentAt;
    }

    public void setLastSentAt(LocalDateTime lastSentAt) {
        this.lastSentAt = lastSentAt;
    }

    public int getSentCount() {
        return sentCount;
    }

    public void setSentCount(int sentCount) {
        this.sentCount = sentCount;
    }

    public LocalDateTime getStoppedAt() {
        return stoppedAt;
    }

    public void setStoppedAt(LocalDateTime stoppedAt) {
        this.stoppedAt = stoppedAt;
    }

    public String getStopReason() {
        return stopReason;
    }

    public void setStopReason(String stopReason) {
        this.stopReason = stopReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
