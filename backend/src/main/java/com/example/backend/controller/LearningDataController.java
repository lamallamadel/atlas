package com.example.backend.controller;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.learning.DossierOutcomeService;
import com.example.backend.learning.LearningDataService;
import com.example.backend.learning.WinLossService;
import com.example.backend.platform.PlatformAction;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Qualité de la donnée d'apprentissage : pour l'agence (part de ses dossiers clos avec une raison
 * codée) et pour la plateforme (seuil d'entraînement du modèle commun, rattrapage des issues).
 */
@RestController
@Tag(name = "Learning data", description = "Qualité des données d'apprentissage")
public class LearningDataController {

    private final LearningDataService quality;
    private final DossierOutcomeService outcomes;
    private final WinLossService winLoss;

    public LearningDataController(
            LearningDataService quality, DossierOutcomeService outcomes, WinLossService winLoss) {
        this.quality = quality;
        this.outcomes = outcomes;
        this.winLoss = winLoss;
    }

    @GetMapping("/api/v1/learning/data-quality")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public LearningDataService.DataQuality agency() {
        return quality.forOrg(TenantContext.getOrgId());
    }

    /** Pourquoi l'agence gagne ou perd ses dossiers (phase 1, lecture seule). */
    @GetMapping("/api/v1/learning/win-loss")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    @RequiresFeature(Feature.MODULE_WIN_LOSS)
    public WinLossService.WinLoss winLoss(@RequestParam(defaultValue = "12") int months) {
        return winLoss.forOrg(TenantContext.getOrgId(), months);
    }

    @GetMapping("/api/v1/admin/learning/data-quality")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public LearningDataService.DataQuality platform() {
        return quality.forPlatform();
    }

    /** Rattrape tout de suite les issues manquantes (sinon fait chaque nuit). */
    @PostMapping("/api/v1/admin/learning/reconcile")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @PlatformAction("LEARNING_RECONCILED")
    public DossierOutcomeService.ReconcileResult reconcile() {
        DossierOutcomeService.ReconcileResult r = outcomes.reconcile(200);
        quality.refreshGauges();
        return r;
    }
}
