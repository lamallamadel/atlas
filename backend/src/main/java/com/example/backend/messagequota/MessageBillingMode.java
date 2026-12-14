package com.example.backend.messagequota;

/**
 * Qui paie les messages d'une agence (SF-08, décision du 2026-12-14 « Garder les deux »).
 *
 * <ul>
 *   <li>{@link #AGENCY} : l'agence a branché ses propres comptes Meta ou Twilio, qui la facturent
 *       directement ; ses messages sont hors quota.
 *   <li>{@link #ATLAS} : l'agence envoie par un compte d'Atlas (numéro WhatsApp sous Atlas,
 *       sous-compte Twilio d'Atlas) ; ses messages comptent dans le quota de son palier.
 * </ul>
 */
public enum MessageBillingMode {
    AGENCY,
    ATLAS
}
