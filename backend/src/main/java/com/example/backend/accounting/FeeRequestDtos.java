package com.example.backend.accounting;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Échanges de l'API des demandes de facture, des avoirs et des règlements (SF-25 § 8). */
public final class FeeRequestDtos {

    private FeeRequestDtos() {}

    /** Part des honoraires facturée à un payeur ({@code SELLER} ou {@code BUYER}). */
    public record Share(String payer, Integer percent, Long billingPartyId) {}

    /**
     * Préparer depuis un dossier gagné : prix final (base d'un honoraire en pourcentage), parts si
     * le payeur est partagé (sinon celles du mandat), taux de TVA proposé (20 % par défaut).
     */
    public record PrepareRequest(
            Long salePriceCents, List<Share> shares, Long billingPartyId, Integer tvaRate) {}

    public record LineInput(
            String label, FeeKind feeKind, Integer quantity, Long unitHtCents, Integer tvaRate) {}

    /** Compléter une demande en préparation : client facturé et lignes (remplacées). */
    public record UpdateRequest(Long billingPartyId, List<LineInput> lines) {}

    public record ReasonRequest(String reason) {}

    /** Ligne de la facture d'origine à créditer, pour ce montant HT (tout le reste si absent). */
    public record CreditLine(Long lineId, Long unitHtCents) {}

    /** Avoir lié à une facture émise : motif obligatoire ; sans ligne citée, toutes les lignes. */
    public record CreditNoteRequest(String reason, List<CreditLine> lines) {}

    public record PaymentRequest(
            PaymentMethod method,
            Long amountCents,
            LocalDate paidOn,
            String reference,
            String bank) {}

    public record LineView(
            Long id,
            int position,
            String label,
            FeeKind feeKind,
            int quantity,
            long unitHtCents,
            int tvaRate,
            long totalHtCents,
            long totalTvaCents,
            long totalTtcCents,
            Long creditedLineId) {

        static LineView of(FeeInvoiceLine l) {
            return new LineView(
                    l.getId(),
                    l.getPosition(),
                    l.getLabel(),
                    l.getFeeKind(),
                    l.getQuantity(),
                    l.getUnitHtCents(),
                    l.getTvaRate(),
                    l.getTotalHtCents(),
                    l.getTotalTvaCents(),
                    l.getTotalTtcCents(),
                    l.getCreditedLineId());
        }
    }

    public record PaymentView(
            Long id,
            Long requestId,
            PaymentMethod method,
            long amountCents,
            LocalDate paidOn,
            String reference,
            String bank,
            PaymentStatus status,
            String cancelReason) {

        static PaymentView of(FeePayment p) {
            return new PaymentView(
                    p.getId(),
                    p.getRequestId(),
                    p.getMethod(),
                    p.getAmountCents(),
                    p.getPaidOn(),
                    p.getReference(),
                    p.getBank(),
                    p.getStatus(),
                    p.getCancelReason());
        }
    }

    public record PartyView(
            Long id,
            BillingPartyKind kind,
            String legalName,
            String addressLine,
            String city,
            String country,
            String ice,
            String taxId,
            String rcNumber,
            String rcCourt,
            String email,
            String phone,
            boolean invoiceable) {

        static PartyView of(BillingParty p) {
            return p == null
                    ? null
                    : new PartyView(
                            p.getId(),
                            p.getKind(),
                            p.getLegalName(),
                            p.getAddressLine(),
                            p.getCity(),
                            p.getCountry(),
                            p.getIce(),
                            p.getTaxId(),
                            p.getRcNumber(),
                            p.getRcCourt(),
                            p.getEmail(),
                            p.getPhone(),
                            p.invoiceable());
        }
    }

    public record PartyInput(
            BillingPartyKind kind,
            String legalName,
            String addressLine,
            String city,
            String country,
            String ice,
            String taxId,
            String rcNumber,
            String rcCourt,
            String email,
            String phone) {}

    /** Honoraires de gestion d'un mois : {@code period} au format AAAA-MM. */
    public record ManagementRequest(
            String period, Long amountHtCents, Integer tvaRate, Long billingPartyId) {}

    /**
     * Une demande telle que l'écran la montre. {@code title} est « Demande n° … » et {@code notice}
     * « Demande de facture, ne vaut pas facture » tant que le logiciel n'a pas rendu de numéro.
     */
    public record FeeRequestView(
            Long id,
            String atlasRef,
            String title,
            String notice,
            Long dossierId,
            Long accountId,
            String period,
            Long mandateId,
            FeeDocumentKind kind,
            Long creditedRequestId,
            FeeRequestStatus status,
            String payer,
            Integer sharePercent,
            Long salePriceCents,
            PartyView billingParty,
            List<LineView> lines,
            long totalHtCents,
            long totalTvaCents,
            long totalTtcCents,
            long paidCents,
            long creditedCents,
            long remainingCents,
            String reason,
            String legalNumber,
            LocalDateTime issuedAt,
            LocalDateTime validatedAt,
            String cancelReason,
            /** Logiciel remplacé qui tient ce document : lecture seule ; sinon null. */
            String replacedSoftware,
            List<PaymentView> payments) {}
}
