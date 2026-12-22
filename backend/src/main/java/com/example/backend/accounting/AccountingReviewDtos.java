package com.example.backend.accounting;

import java.time.LocalDateTime;
import java.util.List;

/** Écran « Comptabilité à traiter » (SF-25, lot 2.4). Aucune clé ni trace technique. */
public final class AccountingReviewDtos {

    private AccountingReviewDtos() {}

    /**
     * Opération refusée, en échec ou bloquée derrière l'une d'elles ; {@code actions} : ce que
     * l'agence peut y faire.
     */
    public record OperationView(
            Long id,
            OutboxOperation operation,
            OutboxStatus status,
            String subject,
            Long requestId,
            Long dossierId,
            String errorCode,
            String message,
            int attempts,
            LocalDateTime since,
            List<String> actions) {}

    public record FindingView(
            Long id,
            AccountingReconFinding.Kind kind,
            Long requestId,
            Long dossierId,
            String subject,
            String atlasValue,
            String remoteValue,
            String message,
            LocalDateTime detectedAt) {}

    /** Règlement au-delà du reste dû, gardé hors des comptes (EX-CPT-012). */
    public record PaymentView(
            Long id,
            Long requestId,
            Long dossierId,
            String subject,
            PaymentMethod method,
            long amountCents,
            java.time.LocalDate paidOn) {}

    public record ReviewView(
            List<OperationView> operations,
            List<FindingView> findings,
            List<PaymentView> payments,
            int total) {}

    public record LinkRequest(Long remoteId) {}

    public record HandledRequest(String legalNumber, String note) {}

    public record ReasonRequest(String reason) {}
}
