package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import org.hibernate.annotations.Filter;

/**
 * Taux de TVA d'Atlas associé à une taxe du logiciel, à partir d'une date (réforme de la TVA, LF
 * 2024).
 */
@Entity
@Table(name = "accounting_tax_mapping")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class AccountingTaxMapping extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "connection_id", nullable = false)
    private Long connectionId;

    @Column(name = "tva_rate", nullable = false)
    private int tvaRate;

    /** Début de validité ; vide : depuis toujours. */
    @Column(name = "valid_from")
    private LocalDate validFrom;

    /** Identifiant dans le logiciel comptable. */
    @Column(name = "remote_id", nullable = false)
    private long remoteId;

    @Column(name = "remote_label", length = 255)
    private String remoteLabel;

    /** Compte CGNC indicatif, à confirmer par le comptable (D-CPT-11). */
    @Column(name = "cgnc_account", length = 10)
    private String cgncAccount;

    protected AccountingTaxMapping() {}

    public AccountingTaxMapping(
            String orgId,
            Long connectionId,
            int tvaRate,
            LocalDate validFrom,
            long remoteId,
            String remoteLabel,
            String cgncAccount) {
        setOrgId(orgId);
        this.connectionId = connectionId;
        this.tvaRate = tvaRate;
        this.validFrom = validFrom;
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

    public int getTvaRate() {
        return tvaRate;
    }

    public LocalDate getValidFrom() {
        return validFrom;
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
