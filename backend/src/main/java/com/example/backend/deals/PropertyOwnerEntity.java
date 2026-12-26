package com.example.backend.deals;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Propriétaire d'un bien et sa quote-part (ADR 0015). Partagé entre organisations, sans identité :
 * le nom vit dans le contact de chaque agence. Lu seulement par {@link EntrustedPropertyService} et
 * l'espace propriétaire.
 */
@Entity
@Table(name = "bien_proprietaire")
public class PropertyOwnerEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "property_id", nullable = false, updatable = false)
    private Long propertyId;

    @Column(name = "owner_org_id")
    private String ownerOrgId;

    @Column(name = "share_percent", precision = 5, scale = 2)
    private BigDecimal sharePercent;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    @Column(name = "ended_on")
    private LocalDate endedOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "created_by")
    private String createdBy;

    protected PropertyOwnerEntity() {}

    public PropertyOwnerEntity(
            Long propertyId, String ownerOrgId, BigDecimal sharePercent, String createdBy) {
        this.propertyId = propertyId;
        this.ownerOrgId = ownerOrgId;
        this.sharePercent = sharePercent;
        this.createdBy = createdBy;
        this.createdAt = LocalDateTime.now();
        this.startedOn = createdAt.toLocalDate();
    }

    public void end() {
        this.endedOn = LocalDate.now();
    }

    public Long getId() {
        return id;
    }

    public Long getPropertyId() {
        return propertyId;
    }

    public String getOwnerOrgId() {
        return ownerOrgId;
    }

    public BigDecimal getSharePercent() {
        return sharePercent;
    }

    public LocalDate getEndedOn() {
        return endedOn;
    }
}
