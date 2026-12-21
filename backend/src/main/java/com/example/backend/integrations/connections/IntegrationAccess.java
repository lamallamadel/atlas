package com.example.backend.integrations.connections;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Une application peut-elle être reliée dans cette agence, par ce membre ? Option {@code
 * addon.integrations} active, application autorisée par l'administrateur (EX-INT-012), non
 * suspendue par l'équipe Atlas (EX-INT-016), et en accès anticipé seulement pour les testeurs
 * inscrits (EX-INT-015, R-INT-10).
 */
@Component
public class IntegrationAccess {

    /** Ce que le membre voit d'une application ; {@link #usable()} dit s'il peut la relier. */
    public record AppAccess(
            boolean allowedByAgency, boolean suspended, boolean earlyAccess, boolean tester) {

        public boolean usable() {
            return allowedByAgency && !suspended && (!earlyAccess || tester);
        }
    }

    private final EntitlementService entitlements;
    private final IntegrationOrgSettingRepository settings;
    private final IntegrationAppStatusRepository appStatuses;
    private final IntegrationTesterRepository testers;

    public IntegrationAccess(
            EntitlementService entitlements,
            IntegrationOrgSettingRepository settings,
            IntegrationAppStatusRepository appStatuses,
            IntegrationTesterRepository testers) {
        this.entitlements = entitlements;
        this.settings = settings;
        this.appStatuses = appStatuses;
        this.testers = testers;
    }

    @Transactional(readOnly = true)
    public boolean featureEnabled(String orgId) {
        return entitlements.isEnabled(orgId, Feature.ADDON_INTEGRATIONS);
    }

    /**
     * L'agenda existait avant le module « Intégrations » et reste ouvert sans lui : une agence où
     * le module est coupé relie toujours Google Agenda ou Outlook depuis Paramètres → Agenda.
     */
    @Transactional(readOnly = true)
    public boolean featureEnabled(String orgId, IntegrationProduct product) {
        return !needsAddon(product) || featureEnabled(orgId);
    }

    static boolean needsAddon(IntegrationProduct product) {
        return product != IntegrationProduct.CALENDAR;
    }

    /** {@code email} vide : le membre n'est pas reconnu comme testeur. */
    @Transactional(readOnly = true)
    public AppAccess of(
            String orgId, String email, IntegrationProvider provider, IntegrationProduct product) {
        boolean allowed =
                settings.findByOrgIdAndProviderAndProduct(orgId, provider, product)
                        .map(IntegrationOrgSetting::isAllowed)
                        .orElse(true);
        IntegrationAppStatus status =
                appStatuses.findByProviderAndProduct(provider, product).orElse(null);
        boolean suspended = status != null && status.isSuspended();
        boolean early = status != null && status.isEarlyAccess();
        boolean tester =
                early
                        && email != null
                        && testers.existsByProviderAndProductAndEmail(
                                provider, product, IntegrationTester.normalize(email));
        return new AppAccess(allowed, suspended, early, tester);
    }

    /** Lève une erreur expliquée si le membre ne peut pas relier cette application. */
    @Transactional(readOnly = true)
    public void require(
            String orgId, String email, IntegrationProvider provider, IntegrationProduct product) {
        if (needsAddon(product)) {
            entitlements.require(orgId, Feature.ADDON_INTEGRATIONS);
        }
        AppAccess access = of(orgId, email, provider, product);
        String app = IntegrationApps.label(provider, product);
        if (access.suspended()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "INTEGRATION_SUSPENDED: " + app + " est momentanément indisponible.");
        }
        if (!access.allowedByAgency()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "INTEGRATION_FORBIDDEN: votre agence n'autorise pas " + app + ".");
        }
        if (access.earlyAccess() && !access.tester()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "INTEGRATION_EARLY_ACCESS: "
                            + app
                            + " est en accès anticipé, réservé aux comptes inscrits comme"
                            + " testeurs.");
        }
    }
}
