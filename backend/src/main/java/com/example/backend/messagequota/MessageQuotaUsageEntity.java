package com.example.backend.messagequota;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Compteur mensuel des messages d'une agence en mode {@link MessageBillingMode#ATLAS} : une ligne
 * par agence et par mois ({@code period} = « 2027-03 »). Les unités : 1 message WhatsApp à modèle =
 * 1, 1 SMS = 10. Les packs achetés s'ajoutent au quota du mois.
 */
@Entity
@Table(name = "message_quota_usage")
public class MessageQuotaUsageEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false)
    private String orgId;

    @Column(name = "period", nullable = false, length = 7)
    private String period;

    @Column(name = "used_units", nullable = false)
    private int usedUnits;

    @Column(name = "pack_units", nullable = false)
    private int packUnits;

    /** Dernière alerte envoyée ce mois : 0, 80 ou 100 (%). */
    @Column(name = "alert_level", nullable = false)
    private int alertLevel;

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

    public String getOrgId() {
        return orgId;
    }

    public void setOrgId(String orgId) {
        this.orgId = orgId;
    }

    public String getPeriod() {
        return period;
    }

    public void setPeriod(String period) {
        this.period = period;
    }

    public int getUsedUnits() {
        return usedUnits;
    }

    public void setUsedUnits(int usedUnits) {
        this.usedUnits = usedUnits;
    }

    public int getPackUnits() {
        return packUnits;
    }

    public void setPackUnits(int packUnits) {
        this.packUnits = packUnits;
    }

    public int getAlertLevel() {
        return alertLevel;
    }

    public void setAlertLevel(int alertLevel) {
        this.alertLevel = alertLevel;
    }
}
