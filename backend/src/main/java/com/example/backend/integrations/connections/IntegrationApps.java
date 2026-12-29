package com.example.backend.integrations.connections;

import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Nom, portée et lecture dans une adresse d'une application (« Google Agenda », « Odoo »…). */
public final class IntegrationApps {

    private IntegrationApps() {}

    /**
     * Portée d'une application : la comptabilité, le CRM et la messagerie d'équipe se relient pour
     * l'agence ; le reste par chaque membre.
     */
    /**
     * Applications qu'un membre relie une seule fois : relier un autre compte remplace le premier.
     * L'agenda reçoit les rendez-vous du membre ; deux agendas les recevraient en double, et
     * l'écran Agenda n'en montre qu'un.
     */
    public static boolean onePerMember(IntegrationProduct product) {
        return product == IntegrationProduct.CALENDAR;
    }

    public static ScopeLevel scopeOf(IntegrationProduct product) {
        return switch (product) {
            case ACCOUNTING, CRM, CHAT -> ScopeLevel.ORG;
            default -> ScopeLevel.USER;
        };
    }

    /** Produit lu dans une adresse ({@code calendar} ou {@code CALENDAR}) ; 400 si inconnu. */
    public static IntegrationProduct product(String value) {
        try {
            return IntegrationProduct.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "UNKNOWN_INTEGRATION: usage inconnu « " + value + " ».");
        }
    }

    /** Éditeur lu dans une adresse ; 400 si inconnu. */
    public static IntegrationProvider provider(String value) {
        try {
            return IntegrationProvider.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "UNKNOWN_INTEGRATION: éditeur inconnu « " + value + " ».");
        }
    }

    public static String label(IntegrationProvider provider, IntegrationProduct product) {
        return switch (product) {
            case CALENDAR -> provider == IntegrationProvider.GOOGLE ? "Google Agenda" : "Outlook";
            case MAIL -> provider == IntegrationProvider.GOOGLE ? "Gmail" : "Outlook (e-mail)";
            case CONTACTS ->
                    provider == IntegrationProvider.GOOGLE ? "Contacts Google" : "Contacts Outlook";
            case FILES -> provider == IntegrationProvider.GOOGLE ? "Google Drive" : "OneDrive";
            case SHEETS -> "Google Sheets";
            case CRM -> "HubSpot";
            case CHAT -> provider == IntegrationProvider.SLACK ? "Slack" : "Microsoft Teams";
            case NOTES -> "Notion";
            case ACCOUNTING -> provider == IntegrationProvider.HISAB ? "Hisab" : "Odoo";
        };
    }

    /** Nom de l'éditeur (« Google », « Microsoft »…). */
    public static String providerLabel(IntegrationProvider provider) {
        return switch (provider) {
            case GOOGLE -> "Google";
            case MICROSOFT -> "Microsoft";
            case HUBSPOT -> "HubSpot";
            case SLACK -> "Slack";
            case NOTION -> "Notion";
            case ODOO -> "Odoo";
            case HISAB -> "Hisab";
        };
    }
}
