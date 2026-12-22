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

/** Journal du logiciel pour les ventes ou pour un mode de règlement. */
@Entity
@Table(name = "accounting_journal_mapping")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingJournalMapping extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "journal_usage", nullable = false, length = 24)
    private JournalUsage usage;

    /** Identifiant dans le logiciel comptable. */
    @Column(name = "remote_id", nullable = false)
    private long remoteId;

    @Column(name = "remote_label", length = 255)
    private String remoteLabel;

    /** Compte CGNC indicatif, à confirmer par le comptable (D-CPT-11). */
    @Column(name = "cgnc_account", length = 10)
    private String cgncAccount;

    protected AccountingJournalMapping() {}

    public AccountingJournalMapping(
            String orgId,
            Long connectionId,
            JournalUsage usage,
            long remoteId,
            String remoteLabel,
            String cgncAccount) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.usage = usage;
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

    public JournalUsage getUsage() {
        return usage;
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
