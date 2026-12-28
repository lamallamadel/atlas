package com.example.backend.listingimport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/**
 * Fiche créée par un import (SF-03, EX-CRM-045) : contact, dossier ou société. L'annulation de
 * l'import repart de cette liste ; l'agence est celle de l'import.
 */
@Entity
@Table(name = "import_job_record")
@org.hibernate.annotations.Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ImportJobRecordEntity {

    public enum Type {
        CONTACT,
        DOSSIER,
        SOCIETE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(name = "entity_type", nullable = false, length = 20)
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Type entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected ImportJobRecordEntity() {}

    ImportJobRecordEntity(String orgId, Long jobId, Type entityType, Long entityId) {
        this.orgId = orgId;
        this.jobId = jobId;
        this.entityType = entityType;
        this.entityId = entityId;
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public Long getJobId() {
        return jobId;
    }

    public Type getEntityType() {
        return entityType;
    }

    public Long getEntityId() {
        return entityId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
