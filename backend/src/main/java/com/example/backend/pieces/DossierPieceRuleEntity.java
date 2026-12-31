package com.example.backend.pieces;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Pièce qu'une agence attend pour un type de dossier (V269, SF-03 EX-CRM-063). Une agence sans
 * ligne pour un type suit le modèle système ({@link PieceCatalog}).
 */
@Entity
@Table(name = "dossier_piece_rule")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
public class DossierPieceRuleEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "case_type", nullable = false, updatable = false, length = 64)
    private String caseType;

    @Column(name = "code", nullable = false, updatable = false, length = 64)
    private String code;

    @Column(name = "label", nullable = false, length = 120)
    private String label;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    protected DossierPieceRuleEntity() {}

    public DossierPieceRuleEntity(
            String orgId, String caseType, String code, String label, int displayOrder) {
        setOrgId(orgId);
        this.caseType = caseType;
        this.code = code;
        this.label = label;
        this.displayOrder = displayOrder;
    }

    public Long getId() {
        return id;
    }

    public String getCaseType() {
        return caseType;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public int getDisplayOrder() {
        return displayOrder;
    }
}
