package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;

/** Objet d'Atlas, sa référence Atlas et son identifiant dans le logiciel comptable. */
@Entity
@Table(name = "accounting_external_ref")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingExternalRef extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private Long connectionId;

    /** {@code PARTNER} pour un client facturé, sinon l'opération qui a créé l'objet. */
    @Enumerated(EnumType.STRING)
    @Column(name = "object_type", nullable = false, length = 24, updatable = false)
    private OutboxOperation objectType;

    @Column(name = "object_id", nullable = false, updatable = false)
    private Long objectId;

    @Column(name = "atlas_ref", nullable = false, length = 80, updatable = false)
    private String atlasRef;

    @Column(name = "remote_id", nullable = false)
    private long remoteId;

    protected AccountingExternalRef() {}

    public AccountingExternalRef(
            String orgId,
            Long connectionId,
            OutboxOperation objectType,
            Long objectId,
            String atlasRef,
            long remoteId) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.objectType = objectType;
        this.objectId = objectId;
        this.atlasRef = atlasRef;
        this.remoteId = remoteId;
    }

    public Long getId() {
        return id;
    }

    public OutboxOperation getObjectType() {
        return objectType;
    }

    public Long getObjectId() {
        return objectId;
    }

    public String getAtlasRef() {
        return atlasRef;
    }

    public long getRemoteId() {
        return remoteId;
    }
}
