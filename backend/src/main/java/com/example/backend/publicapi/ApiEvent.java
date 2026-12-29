package com.example.backend.publicapi;

import com.example.backend.oauthapps.OAuthScope;

import java.util.Map;
import java.util.Set;

/**
 * Événement de l'API publique (SF-20, lot 3.4, EX-API-012), livré aux abonnements de l'agence après
 * le commit. {@code data} ne porte que l'identifiant et les champs utiles (R-API-06) : le nom, le
 * téléphone ou l'e-mail du contact se lisent par l'API avec la clé.
 */
public record ApiEvent(String orgId, String type, Map<String, Object> data) {

    public static final String DOSSIER_CREATED = "dossier.created";
    public static final String DOSSIER_STATUS_CHANGED = "dossier.status_changed";
    public static final String APPOINTMENT_SCHEDULED = "appointment.scheduled";
    public static final String APPOINTMENT_UPDATED = "appointment.updated";
    public static final String APPOINTMENT_CANCELLED = "appointment.cancelled";
    public static final String MESSAGE_RECEIVED = "message.received";
    public static final String ANNONCE_PUBLISHED = "annonce.published";

    /** Les événements auxquels un outil peut s'abonner. */
    public static final Set<String> TYPES =
            Set.of(
                    DOSSIER_CREATED,
                    DOSSIER_STATUS_CHANGED,
                    APPOINTMENT_SCHEDULED,
                    APPOINTMENT_UPDATED,
                    APPOINTMENT_CANCELLED,
                    MESSAGE_RECEIVED,
                    ANNONCE_PUBLISHED);

    /** Accès de lecture qu'une application doit avoir reçu pour cet événement (R-OAU-08). */
    public static OAuthScope scopeOf(String type) {
        if (type.startsWith("appointment.")) {
            return OAuthScope.APPOINTMENTS_READ;
        }
        return type.startsWith("annonce.") ? OAuthScope.ANNONCES_READ : OAuthScope.DOSSIERS_READ;
    }
}
