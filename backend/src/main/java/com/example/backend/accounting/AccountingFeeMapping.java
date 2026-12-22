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

/** Article du logiciel facturé pour un type d'honoraire. */
@Entity
@Table(name = "accounting_fee_mapping")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingFeeMapping extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_kind", nullable = false, length = 24)
    private FeeKind feeKind;

    /** Identifiant dans le logiciel comptable. */
    @Column(name = "remote_id", nullable = false)
    private long remoteId;

    @Column(name = "remote_label", length = 255)
    private String remoteLabel;

    /** Compte CGNC indicatif, à confirmer par le comptable (D-CPT-11). */
    @Column(name = "cgnc_account", length = 10)
    private String cgncAccount;

    protected AccountingFeeMapping() {}

    public AccountingFeeMapping(
            String orgId,
            Long connectionId,
            FeeKind feeKind,
            long remoteId,
            String remoteLabel,
            String cgncAccount) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.feeKind = feeKind;
        this.remoteId = remoteId;
        this.remoteLabel = remoteLabel;
        this.cgncAccount = cgncAccount;
    }

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public FeeKind getFeeKind() {
        return feeKind;
    }

    public long getRemoteId() {
        return remoteId;
    }

    public String getRemoteLabel() {
        return remoteLabel;
    }

    public String getCgncAccount() {
        return cgncAccount;
    }
}
