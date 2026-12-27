package com.example.backend.deals;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** Affaire que l'agence essaie de conclure ; son statut est celui du dossier (ADR 0015). */
@Entity
@Table(name = "opportunity")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.OPPORTUNITY,
        deduceAliasInjectionPoints = false)
@EntityListeners(AuditingEntityListener.class)
public class OpportunityEntity extends BaseEntity {

    public enum Kind {
        PURCHASE,
        RENTAL,
        MANDATE,
        B2B
    }

    /** Comment un bien a été confié : bourse d'Atlas, mandat papier ou accord verbal. */
    public enum Origin {
        ATLAS,
        PAPER,
        VERBAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 16)
    private Kind kind;

    /** Mandat seulement ; vide quand l'agence ne l'a pas dit. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "origin", length = 16)
    private Origin origin;

    @Column(name = "property_id")
    private Long propertyId;

    /** Bien conclu, prix final (dirhams ; loyer mensuel pour une location) et date. */
    @Column(name = "annonce_id")
    private Long annonceId;

    @Column(name = "final_price", precision = 15, scale = 2)
    private java.math.BigDecimal finalPrice;

    @Column(name = "closed_on")
    private java.time.LocalDate closedOn;

    public Long getAnnonceId() {
        return annonceId;
    }

    public void setAnnonceId(Long annonceId) {
        this.annonceId = annonceId;
    }

    public java.math.BigDecimal getFinalPrice() {
        return finalPrice;
    }

    public void setFinalPrice(java.math.BigDecimal finalPrice) {
        this.finalPrice = finalPrice;
    }

    public java.time.LocalDate getClosedOn() {
        return closedOn;
    }

    public void setClosedOn(java.time.LocalDate closedOn) {
        this.closedOn = closedOn;
    }

    public Origin getOrigin() {
        return origin;
    }

    public void setOrigin(Origin origin) {
        this.origin = origin;
    }

    public Long getPropertyId() {
        return propertyId;
    }

    public void setPropertyId(Long propertyId) {
        this.propertyId = propertyId;
    }

    public Long getId() {
        return id;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }
}
