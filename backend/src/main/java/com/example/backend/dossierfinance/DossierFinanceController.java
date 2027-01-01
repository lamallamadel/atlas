package com.example.backend.dossierfinance;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Financement de l'acquéreur et solvabilité du locataire (SF-03 EX-CRM-064 à 069). Module coupé par
 * défaut ({@code module.dossier_finance}) : ces données personnelles financières n'existent pour
 * une agence qu'une fois le module ouvert. Le rôle précis se décide dans le service : l'agent du
 * dossier, un manager ou l'administrateur.
 */
@RestController
@RequiresFeature(Feature.MODULE_DOSSIER_FINANCE)
@Tag(
        name = "Financement et solvabilité",
        description = "Financement de l'acquéreur, solvabilité du locataire")
public class DossierFinanceController {

    /** Corps de {@code PUT /api/v1/dossier-finance/settings}. */
    public record SettingsRequest(Integer effortThresholdPercent) {}

    private final DossierFinanceService finance;
    private final DossierFinanceSettingsService settings;

    public DossierFinanceController(
            DossierFinanceService finance, DossierFinanceSettingsService settings) {
        this.finance = finance;
        this.settings = settings;
    }

    @GetMapping("/api/v1/dossiers/{id}/finance/state")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "État de la carte Financement ou Solvabilité, sans montant")
    public DossierFinanceService.State state(@PathVariable Long id) {
        return finance.state(id);
    }

    @GetMapping("/api/v1/dossiers/{id}/finance")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Financement ou solvabilité d'un dossier ; la lecture est tracée")
    public DossierFinanceService.Finance read(@PathVariable Long id) {
        return finance.read(id);
    }

    @PutMapping("/api/v1/dossiers/{id}/finance")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Enregistrer le financement ou la solvabilité d'un dossier")
    public DossierFinanceService.Finance save(
            @PathVariable Long id, @RequestBody DossierFinanceService.Request request) {
        return finance.save(id, request);
    }

    @DeleteMapping("/api/v1/dossiers/{id}/finance")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Effacer le financement ou la solvabilité d'un dossier")
    public DossierFinanceService.State erase(@PathVariable Long id) {
        return finance.erase(id);
    }

    @GetMapping("/api/v1/dossier-finance/settings")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Seuil du taux d'effort de l'agence")
    public DossierFinanceSettingsService.Settings settings() {
        return settings.get(TenantContext.getOrgId());
    }

    // Réglage de l'agence, comme les règles des dossiers : l'administrateur seul.
    @PutMapping("/api/v1/dossier-finance/settings")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Régler le seuil du taux d'effort")
    public DossierFinanceSettingsService.Settings updateSettings(
            @RequestBody SettingsRequest request) {
        return settings.update(
                TenantContext.getOrgId(),
                request == null ? null : request.effortThresholdPercent());
    }
}
