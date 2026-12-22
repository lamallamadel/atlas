package com.example.backend.accounting.connector;

import java.time.LocalDate;
import java.util.List;

/** Ce qu'Atlas envoie au logiciel comptable et ce qu'il en relit (lot 2.3), en centimes. */
public final class AccountingDocuments {

    private AccountingDocuments() {}

    /** Client facturé ; {@code ice} pour une entreprise. */
    public record PartnerDraft(
            String atlasRef,
            String name,
            boolean company,
            String ice,
            String taxId,
            String rcNumber,
            String street,
            String city,
            String email,
            String phone) {}

    public enum MoveKind {
        INVOICE,
        CREDIT_NOTE
    }

    public record LineDraft(
            String name, long productRemoteId, int quantity, long unitHtCents, long taxRemoteId) {}

    /** Facture ou avoir ; {@code reversedRemoteId} : facture d'origine d'un avoir. */
    public record InvoiceDraft(
            String atlasRef,
            MoveKind kind,
            long partnerRemoteId,
            long journalRemoteId,
            LocalDate date,
            Long reversedRemoteId,
            List<LineDraft> lines) {}

    /** Facture lue : {@code state} {@code draft}, {@code posted} ou {@code cancel}. */
    public record RemoteInvoice(
            long id,
            String state,
            String number,
            long untaxedCents,
            long taxCents,
            long totalCents,
            long residualCents) {

        public boolean posted() {
            return "posted".equals(state);
        }
    }

    public record PaymentDraft(
            String atlasRef,
            long invoiceRemoteId,
            long journalRemoteId,
            long amountCents,
            LocalDate date) {}

    public record RemotePayment(long id, String state) {}
}
