package com.example.backend.platform;

import com.example.backend.billing.BillingSettings;
import com.example.backend.calendar.CalendarProvider;
import com.example.backend.meetings.VideoGateway;
import com.example.backend.referral.ReferralSettings;
import java.util.ArrayList;
import java.util.List;
import org.keycloak.admin.client.Keycloak;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * État des réglages du serveur (EX-PLT-014) : présent ou absent, avec le nom du réglage à remplir.
 * Jamais sa valeur, et sans appeler le service concerné : « présent » ne veut pas dire « testé ».
 */
@Component
public class PlatformSettingsStatus {

    /**
     * @param ready rempli ; faux : la fonction n'est pas proposée ou ne marche pas
     * @param settings réglages du serveur à remplir
     */
    public record Setting(String key, boolean ready, List<String> settings) {}

    private final BillingSettings billing;
    private final List<CalendarProvider> calendars;
    private final ReferralSettings referral;
    private final ObjectProvider<Keycloak> keycloak;
    private final boolean mockAuth;
    private final String ownerTemplate;
    private final String docusignKey;
    private final VideoGateway video;
    private final org.springframework.core.env.Environment env;

    public PlatformSettingsStatus(
            BillingSettings billing,
            List<CalendarProvider> calendars,
            ReferralSettings referral,
            ObjectProvider<Keycloak> keycloak,
            @Value("${atlas.security.mock-auth-enabled:false}") boolean mockAuth,
            @Value("${atlas.owner.alerts.owner-whatsapp-template:}") String ownerTemplate,
            @Value("${docusign.connect.hmac-key:${DOCUSIGN_CONNECT_HMAC_KEY:}}") String docusignKey,
            VideoGateway video,
            org.springframework.core.env.Environment env) {
        this.billing = billing;
        this.calendars = calendars;
        this.referral = referral;
        this.keycloak = keycloak;
        this.mockAuth = mockAuth;
        this.ownerTemplate = ownerTemplate;
        this.docusignKey = docusignKey;
        this.video = video;
        this.env = env;
    }

    public List<Setting> list() {
        List<Setting> out = new ArrayList<>();
        String url = billing.publicBaseUrl();
        out.add(
                new Setting(
                        "PUBLIC_URL",
                        url.startsWith("https://") && !url.contains("localhost"),
                        List.of("PUBLIC_BASE_URL")));
        out.add(
                new Setting(
                        "DIRECTORY",
                        !mockAuth && keycloak.getIfAvailable() != null,
                        List.of("KEYCLOAK_ADMIN_USERNAME", "KEYCLOAK_ADMIN_PASSWORD")));
        BillingSettings.Seller s = billing.seller();
        out.add(
                new Setting(
                        "SELLER",
                        s.name() != null && s.address() != null && s.ice() != null,
                        List.of(
                                "atlas.billing.seller.name",
                                "atlas.billing.seller.address",
                                "atlas.billing.seller.ice")));
        out.add(
                new Setting(
                        "TRANSFER",
                        billing.bank().configured(),
                        List.of("atlas.billing.bank.holder", "atlas.billing.bank.rib")));
        out.add(
                new Setting(
                        "CARD",
                        billing.cardAvailable() && billing.cardConfirmationReady(),
                        List.of("STRIPE_SECRET_KEY", "STRIPE_WEBHOOK_SECRET")));
        out.add(
                new Setting(
                        "OWNER_ALERTS",
                        ownerTemplate != null && !ownerTemplate.isBlank(),
                        List.of("OWNER_ALERT_WHATSAPP_TEMPLATE")));
        for (CalendarProvider c : calendars) {
            String id = c.id().toLowerCase(java.util.Locale.ROOT);
            out.add(
                    new Setting(
                            "CALENDAR_" + c.id().toUpperCase(java.util.Locale.ROOT),
                            c.configured(),
                            List.of(
                                    "atlas.calendar." + id + ".client-id",
                                    "atlas.calendar." + id + ".client-secret")));
        }
        out.add(
                new Setting(
                        "SIGNATURE",
                        docusignKey != null && !docusignKey.isBlank(),
                        List.of("DOCUSIGN_CONNECT_HMAC_KEY")));
        // Rapports programmés : le serveur d'envoi de la plateforme et l'adresse de l'expéditeur.
        String mailHost = env.getProperty("spring.mail.host", "");
        out.add(
                new Setting(
                        "MAIL",
                        !mailHost.isBlank()
                                && !mailHost.equals("localhost")
                                && !env.getProperty("atlas.reports.mail-from", "").isBlank(),
                        List.of("MAIL_HOST", "ATLAS_REPORTS_MAIL_FROM")));
        String mcp = env.getProperty("atlas.mcp.resource-url", "");
        out.add(
                new Setting(
                        "MCP",
                        mcp.startsWith("https://") && !mcp.contains("localhost"),
                        List.of("ATLAS_MCP_RESOURCE_URL")));
        out.add(
                new Setting(
                        "VIDEO",
                        video.ready(),
                        List.of("LIVEKIT_URL", "LIVEKIT_API_KEY", "LIVEKIT_API_SECRET")));
        out.add(
                new Setting(
                        "RETENTION",
                        env.getProperty("atlas.retention.client-messages-months", Integer.class, 0)
                                        > 0
                                && env.getProperty(
                                                "atlas.retention.platform-journal-months",
                                                Integer.class,
                                                0)
                                        > 0,
                        List.of(
                                "ATLAS_RETENTION_CLIENT_MESSAGES_MONTHS",
                                "ATLAS_RETENTION_PLATFORM_JOURNAL_MONTHS")));
        out.add(new Setting("REFERRAL", referral.enabled(), List.of("atlas.referral.enabled")));
        // Demandes de démo (SF-04, décision D1) : l'organisation de l'équipe, pas l'agence de test.
        String platformOrg = env.getProperty("atlas.portal.platform-org-id", "");
        out.add(
                new Setting(
                        "DEMO_ORG",
                        !platformOrg.isBlank() && !platformOrg.equals("ORG-001"),
                        List.of("ATLAS_PLATFORM_ORG_ID")));
        // Plafond de messages d'Atlas IA par formule : sans valeur, pas de limite (coût non
        // mesuré).
        List<String> quota =
                java.util.stream.Stream.of("ESSENTIEL", "AGENCE", "RESEAU", "trial")
                        .map(p -> "atlas.assistant.monthly-messages." + p)
                        .toList();
        out.add(
                new Setting(
                        "ASSISTANT_QUOTA",
                        quota.stream().allMatch(k -> env.getProperty(k, Integer.class, 0) > 0),
                        quota));
        // Sans texte d'annexe publié, aucune agence ne peut allumer l'IA (SF-27).
        out.add(
                new Setting(
                        "AI_ANNEX",
                        !env.getProperty("atlas.ai.annex-version", "").isBlank(),
                        List.of("ATLAS_AI_ANNEX_VERSION")));
        return out;
    }
}
