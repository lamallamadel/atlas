package com.example.backend.pieces;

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
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Pièce d'un dossier que l'agent déclare « vue sur place » (V269, SF-03 EX-CRM-059) : il l'a eue en
 * main sans en garder de copie. La date de la mention est celle de sa création.
 */
@Entity
@Table(name = "dossier_piece_seen")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierPieceSeenEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false, updatable = false)
    private Long dossierId;

    @Column(name = "piece_code", nullable = false, updatable = false, length = 64)
    private String pieceCode;

    @Column(name = "seen_by_name", updatable = false, length = 255)
    private String seenByName;

    protected DossierPieceSeenEntity() {}

    public DossierPieceSeenEntity(
            String orgId, Long dossierId, String pieceCode, String seenByName) {
        setOrgId(orgId);
        this.dossierId = dossierId;
        this.pieceCode = pieceCode;
        this.seenByName = seenByName;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public String getPieceCode() {
        return pieceCode;
    }

    public String getSeenByName() {
        return seenByName;
    }
}
