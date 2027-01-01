package com.example.backend.valuation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Un avis de valeur produit en PDF (SF-33, EX-AGT-088) : qui l'a demandé, quand, pour quelle
 * estimation. Le fichier se fabrique dans le navigateur et n'est pas gardé.
 */
@Entity
@Table(name = "valuation_pdf")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ValuationPdf {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "valuation_id", nullable = false, updatable = false)
    private Long valuationId;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "created_by_name", updatable = false)
    private String createdByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected ValuationPdf() {}

    static ValuationPdf of(
            String orgId,
            Long valuationId,
            String createdBy,
            String createdByName,
            LocalDateTime now) {
        ValuationPdf p = new ValuationPdf();
        p.orgId = orgId;
        p.valuationId = valuationId;
        p.createdBy = createdBy;
        p.createdByName = createdByName;
        p.createdAt = now;
        return p;
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public Long getValuationId() {
        return valuationId;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getCreatedByName() {
        return createdByName;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
