package com.example.backend.accounting;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DealScope;
import com.example.backend.security.DossierScope;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostUpdate;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.hibernate.annotations.Filter;

/**
 * Demande de facture d'honoraires, ou d'avoir lié à une facture émise (SF-25). Atlas ne la numérote
 * jamais : tant que le logiciel comptable n'a pas rendu son numéro légal, elle est une « Demande n°
 * … » qui ne vaut pas facture. Émise, elle est figée (R-CPT-03) : seuls son état de paiement et le
 * montant réglé évoluent, et elle ne se supprime pas ; une correction passe par un avoir. Le refus
 * est fait ici et, en PostgreSQL, par un trigger.
 */
@Entity
@Table(name = "fee_invoice_request")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DealScope.FEE_REQUEST,
        deduceAliasInjectionPoints = false)
public class FeeInvoiceRequest extends BaseEntity {

    /** Ce que porte une demande tant qu'elle n'est pas émise (EX-CPT-009). */
    public static final String NOT_AN_INVOICE = "Demande de facture, ne vaut pas facture";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "dossier_id", updatable = false)
    private Long dossierId;

    /** Compte du client facturé (ADR 0015) ; vide quand le payeur n'a pas de compte. */
    @Column(name = "account_id", updatable = false)
    private Long accountId;

    /** Mois facturé (AAAA-MM) d'honoraires de gestion, sans dossier ; sinon vide. */
    @Column(name = "fee_period", length = 7, updatable = false)
    private String period;

    @Column(name = "mandate_id", updatable = false)
    private Long mandateId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "billing_party_id")
    private BillingParty billingParty;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16, updatable = false)
    private FeeDocumentKind kind;

    @Column(name = "credited_request_id", updatable = false)
    private Long creditedRequestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private FeeRequestStatus status;

    /** Payeur des honoraires (vendeur ou acquéreur), repris du mandat. */
    @Column(name = "payer", length = 16)
    private String payer;

    /** Part des honoraires facturée à ce payeur, quand ils sont partagés (EX-CPT-005). */
    @Column(name = "share_percent")
    private Integer sharePercent;

    /** Prix final saisi, base d'un honoraire en pourcentage. */
    @Column(name = "sale_price_cents")
    private Long salePriceCents;

    @Column(name = "total_ht_cents", nullable = false)
    private long totalHtCents;

    @Column(name = "total_tva_cents", nullable = false)
    private long totalTvaCents;

    @Column(name = "total_ttc_cents", nullable = false)
    private long totalTtcCents;

    @Column(name = "paid_cents", nullable = false)
    private long paidCents;

    /** Motif d'un avoir. */
    @Column(name = "reason", length = 500, updatable = false)
    private String reason;

    @Column(name = "legal_number", length = 64)
    private String legalNumber;

    @Column(name = "issued_at")
    private LocalDateTime issuedAt;

    @Column(name = "validated_at")
    private LocalDateTime validatedAt;

    @Column(name = "validated_by", length = 255)
    private String validatedBy;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @OneToMany(
            mappedBy = "request",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY)
    @OrderBy("position ASC")
    private List<FeeInvoiceLine> lines = new ArrayList<>();

    /** Ce qui était en base au chargement : un document émis ne doit pas en changer. */
    private transient Frozen loaded;

    protected FeeInvoiceRequest() {}

    private FeeInvoiceRequest(Long dossierId, FeeDocumentKind kind) {
        this.dossierId = dossierId;
        this.kind = kind;
        this.status = FeeRequestStatus.DRAFT;
    }

    public static FeeInvoiceRequest invoice(String orgId, Long dossierId, Long mandateId) {
        FeeInvoiceRequest r = new FeeInvoiceRequest(dossierId, FeeDocumentKind.INVOICE);
        r.setOrgId(orgId);
        r.mandateId = mandateId;
        return r;
    }

    /** Honoraires de gestion d'un mois, sur le compte du bailleur et sans dossier. */
    public static FeeInvoiceRequest management(String orgId, Long accountId, String period) {
        FeeInvoiceRequest r = new FeeInvoiceRequest(null, FeeDocumentKind.INVOICE);
        r.setOrgId(orgId);
        r.accountId = accountId;
        r.period = period;
        return r;
    }

    public static FeeInvoiceRequest creditNote(FeeInvoiceRequest origin, String reason) {
        FeeInvoiceRequest r = new FeeInvoiceRequest(origin.dossierId, FeeDocumentKind.CREDIT_NOTE);
        r.setOrgId(origin.getOrgId());
        r.creditedRequestId = origin.id;
        r.mandateId = origin.mandateId;
        r.accountId = origin.accountId;
        r.period = origin.period;
        r.billingParty = origin.billingParty;
        r.payer = origin.payer;
        r.reason = reason;
        return r;
    }

    public String getPeriod() {
        return period;
    }

    public Long getAccountId() {
        return accountId;
    }

    public void setAccountId(Long accountId) {
        this.accountId = accountId;
    }

    /** Référence Atlas unique du document, cherchée dans le logiciel avant toute création. */
    public String atlasRef() {
        return id == null ? null : "AT-" + getOrgId() + "-" + id;
    }

    /** Titre du document : numéro légal une fois émis, sinon « Demande n° … ». */
    public String title() {
        if (legalNumber != null) {
            return (kind == FeeDocumentKind.CREDIT_NOTE ? "Avoir n° " : "Facture n° ")
                    + legalNumber;
        }
        return (kind == FeeDocumentKind.CREDIT_NOTE ? "Demande d'avoir n° " : "Demande n° ") + id;
    }

    public boolean editable() {
        return status == FeeRequestStatus.DRAFT;
    }

    private void requireEditable() {
        if (!editable()) {
            throw new FeeInvoiceLockedException(
                    status.issued()
                            ? "FEE_INVOICE_ISSUED: document émis, à corriger par un avoir."
                            : "FEE_REQUEST_NOT_EDITABLE: seule une demande en préparation se"
                                    + " modifie.");
        }
    }

    public void setBillingParty(BillingParty party) {
        requireEditable();
        this.billingParty = party;
    }

    public void setShare(String payer, Integer sharePercent) {
        requireEditable();
        this.payer = payer;
        this.sharePercent = sharePercent;
    }

    public void setSalePriceCents(Long salePriceCents) {
        requireEditable();
        this.salePriceCents = salePriceCents;
    }

    /** Remplace les lignes et recalcule les totaux comme sommes des lignes. */
    public void replaceLines(List<FeeInvoiceLine> next) {
        requireEditable();
        lines.clear();
        int position = 0;
        for (FeeInvoiceLine line : next) {
            line.attach(this, position++);
            lines.add(line);
        }
        recomputeTotals();
    }

    private void recomputeTotals() {
        totalHtCents = lines.stream().mapToLong(FeeInvoiceLine::getTotalHtCents).sum();
        totalTvaCents = lines.stream().mapToLong(FeeInvoiceLine::getTotalTvaCents).sum();
        totalTtcCents = lines.stream().mapToLong(FeeInvoiceLine::getTotalTtcCents).sum();
    }

    /** Validée par l'administrateur ou le comptable ; part ensuite vers le logiciel. */
    public void markValidated(String by, LocalDateTime at) {
        requireEditable();
        this.status = FeeRequestStatus.READY;
        this.validatedBy = by;
        this.validatedAt = at;
    }

    /** Émise par le logiciel sous ce numéro légal (lot 2.3, ou les tests). */
    public void markIssued(String legalNumber, LocalDateTime at) {
        if (status.issued() || status == FeeRequestStatus.CANCELLED) {
            throw new FeeInvoiceLockedException("FEE_INVOICE_ISSUED: document déjà émis.");
        }
        if (legalNumber == null || legalNumber.isBlank()) {
            throw new IllegalArgumentException("Numéro légal manquant.");
        }
        this.legalNumber = legalNumber;
        this.issuedAt = at;
        this.status = FeeRequestStatus.ISSUED;
    }

    /** Partie vers le logiciel, en attente de son numéro (EX-CPT-014). */
    public void markIssuing() {
        if (status == FeeRequestStatus.READY || status == FeeRequestStatus.REVIEW) {
            status = FeeRequestStatus.ISSUING;
        }
    }

    /** Relancée depuis la revue. */
    public void backToReady() {
        if (status == FeeRequestStatus.REVIEW) {
            status = FeeRequestStatus.READY;
        }
    }

    /** Refusée ou en échec avant émission : à traiter par l'agence (R-CPT-07). */
    public void markReview() {
        if (status == FeeRequestStatus.READY || status == FeeRequestStatus.ISSUING) {
            status = FeeRequestStatus.REVIEW;
        }
    }

    public void cancel(String reason, LocalDateTime at) {
        if (status.issued()) {
            throw new FeeInvoiceLockedException(
                    "FEE_INVOICE_ISSUED: un document émis s'annule par un avoir.");
        }
        if (status == FeeRequestStatus.CANCELLED || status == FeeRequestStatus.ISSUING) {
            throw new FeeInvoiceLockedException(
                    "FEE_REQUEST_NOT_CANCELLABLE: demande déjà annulée ou en cours d'émission.");
        }
        this.status = FeeRequestStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = at;
    }

    /**
     * Réglé et reste dû d'une facture émise : son état suit le réglé et les avoirs émis, sans
     * toucher au reste du document.
     */
    public void applySettlement(long paidCents, long creditedCents) {
        if (kind != FeeDocumentKind.INVOICE || !status.issued()) {
            throw new FeeInvoiceLockedException(
                    "FEE_INVOICE_NOT_ISSUED: seule une facture émise se règle.");
        }
        this.paidCents = paidCents;
        long due = totalTtcCents - creditedCents;
        if (creditedCents >= totalTtcCents) {
            status = FeeRequestStatus.CREDITED;
        } else if (paidCents >= due) {
            status = FeeRequestStatus.PAID;
        } else if (paidCents > 0) {
            status = FeeRequestStatus.PARTIALLY_PAID;
        } else {
            status = FeeRequestStatus.ISSUED;
        }
    }

    @PostLoad
    @PostPersist
    @PostUpdate
    void snapshot() {
        loaded = new Frozen(this);
    }

    @PreUpdate
    void refuseChangeOnceIssued() {
        if (loaded != null && loaded.status.issued() && !loaded.sameDocument(this)) {
            throw new FeeInvoiceLockedException(
                    "FEE_INVOICE_ISSUED: document émis, à corriger par un avoir.");
        }
    }

    @PreRemove
    void refuseRemovalOnceIssued() {
        if (status.issued() || (loaded != null && loaded.status.issued())) {
            throw new FeeInvoiceLockedException(
                    "FEE_INVOICE_ISSUED: un document émis ne se supprime pas.");
        }
    }

    /** Vrai si le document était émis quand il a été lu ou enregistré. */
    boolean frozenInDatabase() {
        return loaded != null && loaded.status.issued();
    }

    /** Champs d'un document émis qui ne changent plus. */
    private record Frozen(
            FeeRequestStatus status,
            long ht,
            long tva,
            long ttc,
            Long partyId,
            String legalNumber,
            LocalDateTime issuedAt) {
        Frozen(FeeInvoiceRequest r) {
            this(
                    r.status,
                    r.totalHtCents,
                    r.totalTvaCents,
                    r.totalTtcCents,
                    r.billingParty == null ? null : r.billingParty.getId(),
                    r.legalNumber,
                    r.issuedAt);
        }

        boolean sameDocument(FeeInvoiceRequest r) {
            Frozen now = new Frozen(r);
            return now.status.issued()
                    && ht == now.ht
                    && tva == now.tva
                    && ttc == now.ttc
                    && Objects.equals(partyId, now.partyId)
                    && Objects.equals(legalNumber, now.legalNumber)
                    && Objects.equals(issuedAt, now.issuedAt);
        }
    }

    public Long getId() {
        return id;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public Long getMandateId() {
        return mandateId;
    }

    public BillingParty getBillingParty() {
        return billingParty;
    }

    public FeeDocumentKind getKind() {
        return kind;
    }

    public Long getCreditedRequestId() {
        return creditedRequestId;
    }

    public FeeRequestStatus getStatus() {
        return status;
    }

    public String getPayer() {
        return payer;
    }

    public Integer getSharePercent() {
        return sharePercent;
    }

    public Long getSalePriceCents() {
        return salePriceCents;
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

    public long getPaidCents() {
        return paidCents;
    }

    public String getReason() {
        return reason;
    }

    public String getLegalNumber() {
        return legalNumber;
    }

    public LocalDateTime getIssuedAt() {
        return issuedAt;
    }

    public LocalDateTime getValidatedAt() {
        return validatedAt;
    }

    public String getValidatedBy() {
        return validatedBy;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public List<FeeInvoiceLine> getLines() {
        return Collections.unmodifiableList(lines);
    }
}
