package com.example.backend.entity.enums;

public enum ActivityType {
    NOTE,
    STATUS_CHANGE,
    APPOINTMENT_CREATED,
    APPOINTMENT_SCHEDULED,
    APPOINTMENT_COMPLETED,
    APPOINTMENT_NO_SHOW,
    MESSAGE_SENT,
    MESSAGE_FAILED,
    CONSENT_GRANTED,
    CONSENT_REVOKED,
    CONSENT_RENEWED,
    CONVERSATION_STARTED,
    CONVERSATION_REPLY,
    APPOINTMENT_CONFIRMED,
    APPOINTMENT_CANCELLED_BY_CLIENT,
    APPOINTMENT_RESCHEDULED_BY_CLIENT,
    ASSIGNMENT_CHANGED,
    /** Appel noté par l'agent (sortant ou entrant, téléphone ou WhatsApp). */
    CALL_LOGGED,
    /** Rendez-vous déplacé par le membre dans son Google Agenda ou son Outlook (SF-16). */
    APPOINTMENT_MOVED_IN_CALENDAR,
    /** Événement supprimé dans l'agenda du membre : rendez-vous « À confirmer » (SF-16). */
    APPOINTMENT_REMOVED_IN_CALENDAR,
    /** Projet d'un prospect précisé en Achat ou en Location (SF-03 EX-CRM-057). */
    CASE_TYPE_CHANGED,
    /** Pièce attendue déclarée « vue sur place » par l'agent (SF-03 EX-CRM-059). */
    PIECE_SEEN_ON_SITE,
    /** Mention « vue sur place » retirée d'une pièce attendue (SF-03 EX-CRM-059). */
    PIECE_SEEN_REMOVED,
    /** Financement ou solvabilité renseigné ou modifié ; la ligne ne porte aucun montant. */
    FINANCE_UPDATED,
    /** Financement ou solvabilité effacé (SF-03 EX-CRM-067). */
    FINANCE_ERASED,
    /** Estimation de l'agence ou conditions de location d'un mandat modifiées (EX-CRM-074). */
    MANDATE_TERMS_UPDATED,
    /** Candidat retenu désigné ou remplacé sur un mandat de location (SF-03 EX-CRM-087). */
    CANDIDATE_RETAINED,
    /** Candidat retenu retiré d'un mandat de location (SF-03 EX-CRM-087). */
    CANDIDATE_RELEASED
}
