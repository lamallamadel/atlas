package com.example.backend.billing;

import java.time.LocalDateTime;

/**
 * Ce que l'agence peut faire, déduit des dates (rien n'est basculé par une tâche planifiée) :
 *
 * <ul>
 *   <li>pendant l'essai ou une période payée : accès complet ;
 *   <li>ensuite, sans paiement : délai de grâce de quelques jours, accès complet avec un bandeau ;
 *   <li>après le délai, ou dès la fin de la période après une résiliation : lecture seule. Les
 *       données restent visibles et les annonces en ligne ; créer et modifier est refusé.
 * </ul>
 *
 * @param coveredUntil fin de l'essai ou de la dernière période payée
 * @param readOnlyFrom date de passage en lecture seule (null si couvert sans échéance)
 */
public record SubscriptionAccess(
        State state, LocalDateTime coveredUntil, LocalDateTime readOnlyFrom) {

    public enum State {
        TRIAL,
        ACTIVE,
        PAYMENT_DUE,
        READ_ONLY,
        COMPLIMENTARY
    }

    public boolean canWrite() {
        return state != State.READ_ONLY;
    }

    public static SubscriptionAccess complimentary() {
        return new SubscriptionAccess(State.COMPLIMENTARY, null, null);
    }

    public static SubscriptionAccess of(
            SubscriptionStatus status,
            LocalDateTime trialEndsAt,
            LocalDateTime paidUntil,
            LocalDateTime now,
            int graceDays) {
        if (status == SubscriptionStatus.COMPLIMENTARY) {
            return complimentary();
        }
        LocalDateTime covered =
                paidUntil != null && paidUntil.isAfter(trialEndsAt) ? paidUntil : trialEndsAt;
        if (now.isBefore(covered)) {
            boolean paid = paidUntil != null && now.isBefore(paidUntil);
            LocalDateTime end =
                    status == SubscriptionStatus.CANCELLED ? covered : covered.plusDays(graceDays);
            return new SubscriptionAccess(paid ? State.ACTIVE : State.TRIAL, covered, end);
        }
        if (status == SubscriptionStatus.CANCELLED) {
            return new SubscriptionAccess(State.READ_ONLY, covered, covered);
        }
        LocalDateTime graceEnd = covered.plusDays(graceDays);
        return new SubscriptionAccess(
                now.isBefore(graceEnd) ? State.PAYMENT_DUE : State.READ_ONLY, covered, graceEnd);
    }
}
