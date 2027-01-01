package com.example.backend.dossiermandate;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Estimation de l'agence sur un mandat de vente (V272, SF-03 EX-CRM-070) : une fourchette basse et
 * haute, une ligne au plus par dossier. Rien d'autre que ce paquet ne la lit (vérifié par {@code
 * DossierMandateEstimateIsolationTest}) : elle n'apparaît pas dans l'espace du propriétaire.
 */
@Entity
@Table(name = "dossier_mandate_estimate")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierMandateEstimateEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false, updatable = false)
    private Long dossierId;

    @Column(name = "estimate_low", nullable = false, precision = 15, scale = 2)
    private BigDecimal estimateLow;

    @Column(name = "estimate_high", nullable = false, precision = 15, scale = 2)
    private BigDecimal estimateHigh;

    @Column(name = "updated_by_name", length = 255)
    private String updatedByName;

    protected DossierMandateEstimateEntity() {}

    public DossierMandateEstimateEntity(String orgId, Long dossierId) {
        setOrgId(orgId);
        this.dossierId = dossierId;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public BigDecimal getEstimateLow() {
        return estimateLow;
    }

    public void setEstimateLow(BigDecimal estimateLow) {
        this.estimateLow = estimateLow;
    }

    public BigDecimal getEstimateHigh() {
        return estimateHigh;
    }

    public void setEstimateHigh(BigDecimal estimateHigh) {
        this.estimateHigh = estimateHigh;
    }

    public String getUpdatedByName() {
        return updatedByName;
    }

    public void setUpdatedByName(String updatedByName) {
        this.updatedByName = updatedByName;
    }
}
