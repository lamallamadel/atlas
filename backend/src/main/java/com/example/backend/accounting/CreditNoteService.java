package com.example.backend.accounting;

import static com.example.backend.accounting.FeeRequestService.bad;
import static com.example.backend.accounting.FeeRequestService.conflict;

import com.example.backend.accounting.FeeRequestDtos.CreditLine;
import com.example.backend.accounting.FeeRequestDtos.CreditNoteRequest;
import com.example.backend.accounting.FeeRequestDtos.FeeRequestView;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Avoirs (EX-CPT-010, UC-CPT3) : une facture émise ne change plus, elle se corrige par un avoir
 * total ou partiel lié à elle, avec un motif. Les avoirs en cours comptent déjà : on ne crédite
 * jamais deux fois la même somme.
 */
@Service
public class CreditNoteService {

    private final FeeInvoiceRequestRepository requests;
    private final FeeRequestService feeRequests;
    private final AccountingOutboxService outbox;

    public CreditNoteService(
            FeeInvoiceRequestRepository requests,
            FeeRequestService feeRequests,
            AccountingOutboxService outbox) {
        this.requests = requests;
        this.feeRequests = feeRequests;
        this.outbox = outbox;
    }

    @Transactional
    public FeeRequestView create(Long invoiceId, CreditNoteRequest in) {
        AccessPolicy.requireCanValidateFeeRequest();
        if (in == null || in.reason() == null || in.reason().isBlank()) {
            throw bad("REASON_REQUIRED: indiquez le motif de l'avoir.");
        }
        FeeInvoiceRequest origin = feeRequests.require(invoiceId);
        if (origin.getKind() != FeeDocumentKind.INVOICE
                || !origin.getStatus().issued()
                || origin.getStatus() == FeeRequestStatus.CREDITED) {
            throw conflict(
                    "FEE_INVOICE_NOT_ISSUED: un avoir se fait sur une facture émise et pas déjà"
                            + " entièrement créditée.");
        }
        feeRequests.requireCurrentSoftware(origin);
        Map<Long, Long> remaining = remainingHtByLine(origin);
        Map<Long, FeeInvoiceLine> byId = new HashMap<>();
        origin.getLines().forEach(l -> byId.put(l.getId(), l));

        List<FeeInvoiceLine> lines = new ArrayList<>();
        if (in.lines() == null || in.lines().isEmpty()) {
            for (FeeInvoiceLine l : origin.getLines()) {
                long left = remaining.getOrDefault(l.getId(), 0L);
                if (left > 0) {
                    lines.add(creditOf(l, left));
                }
            }
        } else {
            for (CreditLine c : in.lines()) {
                FeeInvoiceLine l = c == null ? null : byId.get(c.lineId());
                if (l == null) {
                    throw bad("CREDIT_LINE_UNKNOWN: la ligne n'appartient pas à cette facture.");
                }
                long left = remaining.getOrDefault(l.getId(), 0L);
                long amount = c.unitHtCents() == null ? left : c.unitHtCents();
                if (amount <= 0 || amount > left) {
                    throw bad(
                            "CREDIT_AMOUNT_INVALID: montant HT positif, au plus ce qui reste à"
                                    + " créditer sur la ligne.");
                }
                lines.add(creditOf(l, amount));
            }
        }
        if (lines.isEmpty()) {
            throw conflict("NOTHING_TO_CREDIT: tout est déjà crédité ou en cours d'avoir.");
        }
        FeeInvoiceRequest note = FeeInvoiceRequest.creditNote(origin, in.reason().trim());
        note.replaceLines(lines);
        feeRequests.requireSendable(note);
        note.markValidated(CurrentUser.id().orElse(null), LocalDateTime.now());
        note = requests.save(note);
        outbox.enqueueDocument(note, origin);
        return feeRequests.view(note);
    }

    /** HT restant à créditer par ligne, après les avoirs émis ou en cours (non annulés). */
    private Map<Long, Long> remainingHtByLine(FeeInvoiceRequest origin) {
        Map<Long, Long> left = new HashMap<>();
        origin.getLines().forEach(l -> left.put(l.getId(), l.getTotalHtCents()));
        for (FeeInvoiceRequest note : requests.findByCreditedRequestId(origin.getId())) {
            if (note.getStatus() == FeeRequestStatus.CANCELLED) {
                continue;
            }
            for (FeeInvoiceLine l : note.getLines()) {
                left.computeIfPresent(l.getCreditedLineId(), (k, v) -> v - l.getTotalHtCents());
            }
        }
        return left;
    }

    private static FeeInvoiceLine creditOf(FeeInvoiceLine origin, long htCents) {
        return new FeeInvoiceLine(
                "Avoir : " + origin.getLabel(),
                origin.getFeeKind(),
                1,
                htCents,
                origin.getTvaRate(),
                origin.getId());
    }
}
