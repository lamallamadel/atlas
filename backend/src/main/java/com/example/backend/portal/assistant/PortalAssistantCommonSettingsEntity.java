package com.example.backend.portal.assistant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Réglages de l'assistant du portail commun (SF-33, EX-AGT-110) : une seule ligne, écrite par
 * l'équipe Atlas depuis la console de la plateforme. Table hors filtre d'agence : elle n'appartient
 * à aucune.
 */
@Entity
@Table(name = "portal_assistant_settings")
public class PortalAssistantCommonSettingsEntity {

    /** Identifiant de la seule ligne ; la base refuse toute autre valeur. */
    static final short SINGLE = 1;

    @Id private Short id;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "daily_cap", nullable = false)
    private int dailyCap;

    /** Budget d'IA du mois, en dirhams ; null tant qu'il n'est pas réglé. */
    @Column(name = "monthly_budget")
    private Integer monthlyBudget;

    @Column(name = "changed_by")
    private String changedBy;

    @Column(name = "changed_by_name")
    private String changedByName;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected PortalAssistantCommonSettingsEntity() {}

    PortalAssistantCommonSettingsEntity(boolean enabled, int dailyCap) {
        this.id = SINGLE;
        this.enabled = enabled;
        this.dailyCap = dailyCap;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getDailyCap() {
        return dailyCap;
    }

    public Integer getMonthlyBudget() {
        return monthlyBudget;
    }

    public String getChangedByName() {
        return changedByName;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    void change(
            boolean enabled,
            int dailyCap,
            Integer monthlyBudget,
            String changedBy,
            String changedByName) {
        this.enabled = enabled;
        this.dailyCap = dailyCap;
        this.monthlyBudget = monthlyBudget;
        this.changedBy = changedBy;
        this.changedByName = changedByName;
        this.updatedAt = LocalDateTime.now();
    }
}
