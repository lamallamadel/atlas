package com.example.backend.integrations.connections;

/** Nom d'une application tel que le membre le lit (« Google Agenda », « Odoo »…). */
public final class IntegrationApps {

    private IntegrationApps() {}

    public static String label(IntegrationProvider provider, IntegrationProduct product) {
        return switch (product) {
            case CALENDAR -> provider == IntegrationProvider.GOOGLE ? "Google Agenda" : "Outlook";
            case MAIL -> provider == IntegrationProvider.GOOGLE ? "Gmail" : "Outlook (e-mail)";
            case CONTACTS ->
                    provider == IntegrationProvider.GOOGLE
                            ? "Contacts Google"
                            : "Contacts Outlook";
            case FILES -> provider == IntegrationProvider.GOOGLE ? "Google Drive" : "OneDrive";
            case SHEETS -> "Google Sheets";
            case CRM -> "HubSpot";
            case CHAT -> provider == IntegrationProvider.SLACK ? "Slack" : "Microsoft Teams";
            case NOTES -> "Notion";
            case ACCOUNTING -> provider == IntegrationProvider.HISAB ? "Hisab" : "Odoo";
        };
    }
}
