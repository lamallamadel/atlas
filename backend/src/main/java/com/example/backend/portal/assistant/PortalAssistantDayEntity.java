package com.example.backend.portal.assistant;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Compteur du jour de l'assistant du portail (SF-33, EX-AGT-040) : une ligne par organisation et
 * par jour. Fenêtres ouvertes et visiteurs transmis, sans aucune donnée personnelle.
 *
 * <p>Les compteurs ne sont jamais lus ni écrits par l'entité : {@link PortalAssistantDayRepository}
 * les augmente en base d'une seule requête, pour que deux ouvertures simultanées ne passent pas le
 * plafond.
 */
@Entity
@Table(name = "portal_assistant_day")
public class PortalAssistantDayEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false)
    private String orgId;

    @Column(name = "on_day", nullable = false)
    private LocalDate day;

    @Column(name = "conversations", nullable = false)
    private int conversations;

    @Column(name = "handoffs", nullable = false)
    private int handoffs;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected PortalAssistantDayEntity() {}

    PortalAssistantDayEntity(String orgId, LocalDate day) {
        this.orgId = orgId;
        this.day = day;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public LocalDate getDay() {
        return day;
    }
}
