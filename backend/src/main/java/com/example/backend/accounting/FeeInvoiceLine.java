package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.Filter;

/**
 * Ligne d'une demande de facture ou d'avoir : HT, TVA et TTC calculés au centime à la création
 * (EX-CPT-007), jamais modifiés ensuite ; une ligne d'un document émis ne s'ajoute, ne change ni ne
 * se supprime (R-CPT-03).
 */
@Entity
@Table(name = "fee_invoice_line")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.FEE_CHILD,
        deduceAliasInjectionPoints = false)
public class FeeInvoiceLine extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_id", nullable = false, updatable = false)
    private FeeInvoiceRequest request;

    @Column(name = "dossier_id", updatable = false)
    private Long dossierId;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "label", nullable = false, length = 255, updatable = false)
    private String label;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_kind", nullable = false, length = 24, updatable = false)
    private FeeKind feeKind;

    @Column(name = "quantity", nullable = false, updatable = false)
    private int quantity;

    @Column(name = "unit_ht_cents", nullable = false, updatable = false)
    private long unitHtCents;

    @Column(name = "tva_rate", nullable = false, updatable = false)
    private int tvaRate;

    @Column(name = "total_ht_cents", nullable = false, updatable = false)
    private long totalHtCents;

    @Column(name = "total_tva_cents", nullable = false, updatable = false)
    private long totalTvaCents;

    @Column(name = "total_ttc_cents", nullable = false, updatable = false)
    private long totalTtcCents;

    /** Ligne de la facture d'origine que cette ligne d'avoir corrige. */
    @Column(name = "credited_line_id", updatable = false)
    private Long creditedLineId;

    protected FeeInvoiceLine() {}

    public FeeInvoiceLine(
            String label,
            FeeKind feeKind,
            int quantity,
            long unitHtCents,
            int tvaRate,
            Long creditedLineId) {
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("LINE_LABEL_REQUIRED: libellé de ligne manquant.");
        }
        if (quantity < 1 || unitHtCents < 0) {
            throw new IllegalArgumentException(
                    "LINE_AMOUNT_INVALID: quantité d'au moins 1 et montant positif.");
        }
        if (!FeeAmounts.TVA_RATES.contains(tvaRate)) {
            throw new IllegalArgumentException(
                    "TVA_RATE_INVALID: taux de TVA attendu 0, 7, 10, 14 ou 20 %.");
        }
        this.label = label.trim();
        this.feeKind = feeKind == null ? FeeKind.OTHER : feeKind;
        this.quantity = quantity;
        this.unitHtCents = unitHtCents;
        this.tvaRate = tvaRate;
        this.creditedLineId = creditedLineId;
        this.totalHtCents = Math.multiplyExact(unitHtCents, quantity);
        this.totalTvaCents = FeeAmounts.tva(totalHtCents, tvaRate);
        this.totalTtcCents = totalHtCents + totalTvaCents;
    }

    void attach(FeeInvoiceRequest request, int position) {
        this.request = request;
        this.dossierId = request.getDossierId();
        setOrgId(request.getOrgId());
        this.position = position;
    }

    @PrePersist
    @PreUpdate
    @PreRemove
    void refuseOnIssuedDocument() {
        if (request != null && request.frozenInDatabase()) {
            throw new FeeInvoiceLockedException(
                    "FEE_INVOICE_ISSUED: les lignes d'un document émis sont figées.");
        }
    }

    public Long getId() {
        return id;
    }

    public FeeInvoiceRequest getRequest() {
        return request;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public int getPosition() {
        return position;
    }

    public String getLabel() {
        return label;
    }

    public FeeKind getFeeKind() {
        return feeKind;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getUnitHtCents() {
        return unitHtCents;
    }

    public int getTvaRate() {
        return tvaRate;
    }

    public long getTotalHtCents() {
        return totalHtCents;
    }

    public long getTotalTvaCents() {
        return totalTvaCents;
    }

    public long getTotalTtcCents() {
        return totalTtcCents;
    }

    public Long getCreditedLineId() {
        return creditedLineId;
    }
}
