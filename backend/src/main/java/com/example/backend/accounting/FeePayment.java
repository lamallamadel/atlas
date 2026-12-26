package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Règlement d'un client saisi dans Atlas (R-CPT-08) : il part vers le logiciel, qui le lettre avec
 * la facture. Annulé avec un motif (chèque rejeté), jamais supprimé.
 */
@Entity
@Table(name = "fee_payment")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.FEE_CHILD,
        deduceAliasInjectionPoints = false)
public class FeePayment extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, updatable = false)
    private Long requestId;

    @Column(name = "dossier_id", updatable = false)
    private Long dossierId;

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 16, updatable = false)
    private PaymentMethod method;

    @Column(name = "amount_cents", nullable = false, updatable = false)
    private long amountCents;

    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    /** Numéro du chèque ou référence du virement. */
    @Column(name = "reference", length = 64, updatable = false)
    private String reference;

    @Column(name = "bank", length = 120, updatable = false)
    private String bank;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private PaymentStatus status;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    protected FeePayment() {}

    public FeePayment(
            FeeInvoiceRequest invoice,
            PaymentMethod method,
            long amountCents,
            LocalDate paidOn,
            String reference,
            String bank,
            PaymentStatus status) {
        setOrgId(invoice.getOrgId());
        this.requestId = invoice.getId();
        this.dossierId = invoice.getDossierId();
        this.method = method;
        this.amountCents = amountCents;
        this.paidOn = paidOn;
        this.reference = reference;
        this.bank = bank;
        this.status = status;
    }

    public void cancel(String reason, LocalDateTime at) {
        if (status == PaymentStatus.CANCELLED) {
            throw new FeeInvoiceLockedException(
                    "PAYMENT_ALREADY_CANCELLED: règlement déjà annulé.");
        }
        this.status = PaymentStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = at;
    }

    public Long getId() {
        return id;
    }

    public Long getRequestId() {
        return requestId;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }

    public String getReference() {
        return reference;
    }

    public String getBank() {
        return bank;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
