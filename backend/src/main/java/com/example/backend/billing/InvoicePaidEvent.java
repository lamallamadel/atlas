package com.example.backend.billing;

import java.time.LocalDateTime;

/**
 * Facture d'abonnement payée (virement reçu ou prélèvement par carte), publiée dans la transaction
 * du paiement. Le parrainage s'en sert pour compter les mois payés d'une agence filleule (SF-14,
 * R-PAR-04) ; un mois entièrement offert ({@code amountHtCents} nul) ne compte pas.
 */
public record InvoicePaidEvent(
        String orgId,
        Long invoiceId,
        BillingPeriod period,
        long amountHtCents,
        LocalDateTime paidAt) {}
