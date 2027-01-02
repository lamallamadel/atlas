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
 * Honoraires d'un mandat de vente conclu hors d'Atlas (V280, SF-03 EX-CRM-086) : pourcentage ou
 * forfait, et qui les paie. Une ligne au plus par dossier. Un mandat signé sur Atlas porte les
 * siens : il n'a jamais de ligne ici.
 */
@Entity
@Table(name = "dossier_mandate_fee")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierMandateFeeEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false, updatable = false)
    private Long dossierId;

    /** {@code PERCENT} ou {@code FLAT}, comme sur un mandat signé sur Atlas. */
    @Column(name = "commission_kind", nullable = false, length = 16)
    private String commissionKind;

    @Column(name = "commission_value", nullable = false, precision = 15, scale = 2)
    private BigDecimal commissionValue;

    /** {@code SELLER}, {@code BUYER} ou {@code SHARED}. */
    @Column(name = "commission_payer", nullable = false, length = 16)
    private String commissionPayer;

    @Column(name = "updated_by_name", length = 255)
    private String updatedByName;

    protected DossierMandateFeeEntity() {}

    public DossierMandateFeeEntity(String orgId, Long dossierId) {
        setOrgId(orgId);
        this.dossierId = dossierId;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public String getCommissionKind() {
        return commissionKind;
    }

    public void setCommissionKind(String commissionKind) {
        this.commissionKind = commissionKind;
    }

    public BigDecimal getCommissionValue() {
        return commissionValue;
    }

    public void setCommissionValue(BigDecimal commissionValue) {
        this.commissionValue = commissionValue;
    }

    public String getCommissionPayer() {
        return commissionPayer;
    }

    public void setCommissionPayer(String commissionPayer) {
        this.commissionPayer = commissionPayer;
    }

    public String getUpdatedByName() {
        return updatedByName;
    }

    public void setUpdatedByName(String updatedByName) {
        this.updatedByName = updatedByName;
    }
}
