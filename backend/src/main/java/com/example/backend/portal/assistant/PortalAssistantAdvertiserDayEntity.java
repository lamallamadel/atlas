package com.example.backend.portal.assistant;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Compteur du jour de l'assistant du portail commun, par annonceur (SF-33, EX-AGT-111) : annonces
 * citées par ses recherches, visiteurs transmis, passages de main refusés. L'annonceur est
 * l'organisation d'une agence, ou {@link PortalAssistantNeutrality#OWNERS} pour tous les
 * particuliers ensemble. Aucune donnée personnelle.
 *
 * <p>Les compteurs ne sont jamais lus ni écrits par l'entité : {@link
 * PortalAssistantAdvertiserDayRepository} les augmente en base d'une seule requête.
 */
@Entity
@Table(name = "portal_assistant_advertiser_day")
public class PortalAssistantAdvertiserDayEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "advertiser", nullable = false)
    private String advertiser;

    @Column(name = "on_day", nullable = false)
    private LocalDate day;

    @Column(name = "cited", nullable = false)
    private int cited;

    @Column(name = "handoffs", nullable = false)
    private int handoffs;

    @Column(name = "refused", nullable = false)
    private int refused;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    protected PortalAssistantAdvertiserDayEntity() {}

    PortalAssistantAdvertiserDayEntity(String advertiser, LocalDate day) {
        this.advertiser = advertiser;
        this.day = day;
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getAdvertiser() {
        return advertiser;
    }

    public LocalDate getDay() {
        return day;
    }
}
