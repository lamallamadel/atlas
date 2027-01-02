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
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * Candidat retenu d'un mandat de location (V281, SF-03 EX-CRM-087) : le dossier du locataire que
 * l'agence retient pour le bien. Une ligne au plus par mandat. Le périmètre « mes dossiers » se lit
 * sur le mandat ({@code dossier_id}) ; le dossier du candidat est relu avec les droits de
 * l'utilisateur avant d'en montrer quoi que ce soit.
 */
@Entity
@Table(name = "dossier_retained_candidate")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@EntityListeners(AuditingEntityListener.class)
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class DossierRetainedCandidateEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", nullable = false, updatable = false)
    private Long dossierId;

    @Column(name = "candidate_dossier_id", nullable = false)
    private Long candidateDossierId;

    @Column(name = "retained_by_name", length = 255)
    private String retainedByName;

    protected DossierRetainedCandidateEntity() {}

    public DossierRetainedCandidateEntity(String orgId, Long dossierId) {
        setOrgId(orgId);
        this.dossierId = dossierId;
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public Long getCandidateDossierId() {
        return candidateDossierId;
    }

    public void setCandidateDossierId(Long candidateDossierId) {
        this.candidateDossierId = candidateDossierId;
    }

    public String getRetainedByName() {
        return retainedByName;
    }

    public void setRetainedByName(String retainedByName) {
        this.retainedByName = retainedByName;
    }
}
