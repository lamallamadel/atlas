package com.example.backend.accounting;

import static com.example.backend.accounting.FeeRequestService.bad;
import static com.example.backend.accounting.FeeRequestService.conflict;

import com.example.backend.accounting.FeeRequestDtos.FeeRequestView;
import com.example.backend.accounting.FeeRequestDtos.PaymentRequest;
import com.example.backend.security.AccessPolicy;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Règlements des clients (EX-CPT-011, EX-CPT-012, UC-CPT2), saisis par l'administrateur ou le
 * comptable sur une facture émise. Un règlement supérieur au reste dû n'est ni compté ni envoyé :
 * il attend en revue. L'annulation (chèque rejeté) demande un motif.
 */
@Service
public class FeePaymentService {

    private final FeePaymentRepository payments;
    private final FeeRequestService feeRequests;

    private final AccountingOutboxService outbox;

    public FeePaymentService(
            FeePaymentRepository payments,
            FeeRequestService feeRequests,
            AccountingOutboxService outbox) {
        this.payments = payments;
        this.feeRequests = feeRequests;
        this.outbox = outbox;
    }

    private com.example.backend.deals.DealConversionService deals;

    /** Personnes et affaires de l'ADR 0015 ; absent des tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeals(com.example.backend.deals.DealConversionService deals) {
        this.deals = deals;
    }

    @Transactional
    public FeeRequestView record(Long invoiceId, PaymentRequest in) {
        AccessPolicy.requireCanRecordPayment();
        if (in == null || in.method() == null) {
            throw bad("PAYMENT_METHOD_REQUIRED: virement, carte, chèque ou espèces ?");
        }
        if (in.amountCents() == null || in.amountCents() <= 0) {
            throw bad("PAYMENT_AMOUNT_INVALID: montant positif attendu.");
        }
        if (in.paidOn() == null || in.paidOn().isAfter(LocalDate.now())) {
            throw bad("PAYMENT_DATE_INVALID: date du règlement, au plus aujourd'hui.");
        }
        if (in.method() == PaymentMethod.CHECK && (blank(in.reference()) || blank(in.bank()))) {
            throw bad("CHECK_DETAILS_REQUIRED: numéro du chèque et banque attendus.");
        }
        FeeInvoiceRequest invoice = feeRequests.require(invoiceId);
        if (invoice.getKind() != FeeDocumentKind.INVOICE
                || !invoice.getStatus().issued()
                || invoice.getStatus() == FeeRequestStatus.CREDITED) {
            throw conflict("FEE_INVOICE_NOT_ISSUED: seule une facture émise se règle.");
        }
        feeRequests.requireCurrentSoftware(invoice);
        long credited = feeRequests.creditedCents(invoice);
        long due = invoice.getTotalTtcCents() - credited - invoice.getPaidCents();
        boolean tooMuch = in.amountCents() > due;
        FeePayment saved =
                payments.save(
                        new FeePayment(
                                invoice,
                                in.method(),
                                in.amountCents(),
                                in.paidOn(),
                                trim(in.reference()),
                                trim(in.bank()),
                                tooMuch ? PaymentStatus.REVIEW : PaymentStatus.RECORDED));
        if (!tooMuch) {
            invoice.applySettlement(invoice.getPaidCents() + in.amountCents(), credited);
            outbox.enqueuePayment(saved);
            settled(invoice);
        }
        return feeRequests.view(invoice);
    }

    @Transactional
    public FeeRequestView cancel(Long paymentId, String reason) {
        AccessPolicy.requireCanRecordPayment();
        if (reason == null || reason.isBlank()) {
            throw bad("REASON_REQUIRED: indiquez le motif de l'annulation.");
        }
        FeePayment payment =
                payments.findById(paymentId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Règlement introuvable."));
        boolean counted = payment.getStatus() == PaymentStatus.RECORDED;
        FeeInvoiceRequest invoice = feeRequests.require(payment.getRequestId());
        if (counted) {
            feeRequests.requireCurrentSoftware(invoice);
        }
        payment.cancel(reason.trim(), LocalDateTime.now());
        if (counted) {
            invoice.applySettlement(
                    invoice.getPaidCents() - payment.getAmountCents(),
                    feeRequests.creditedCents(invoice));
            outbox.cancelPayment(payment);
            settled(invoice);
        }
        return feeRequests.view(invoice);
    }

    private void settled(FeeInvoiceRequest invoice) {
        if (deals != null) {
            deals.feesChanged(invoice.getOrgId(), invoice.getDossierId());
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return blank(s) ? null : s.trim();
    }
}
