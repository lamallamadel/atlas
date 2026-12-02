package com.example.backend.controller;

import com.example.backend.learning.DossierOutcomeService;
import com.example.backend.learning.LearningDataService;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    public LearningDataController(LearningDataService quality, DossierOutcomeService outcomes) {
        this.quality = quality;
        this.outcomes = outcomes;
    }

    @GetMapping("/api/v1/learning/data-quality")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public LearningDataService.DataQuality agency() {
        return quality.forOrg(TenantContext.getOrgId());
    }

    @GetMapping("/api/v1/admin/learning/data-quality")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public LearningDataService.DataQuality platform() {
        return quality.forPlatform();
    }

    /** Rattrape tout de suite les issues manquantes (sinon fait chaque nuit). */
    @PostMapping("/api/v1/admin/learning/reconcile")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public DossierOutcomeService.ReconcileResult reconcile() {
        DossierOutcomeService.ReconcileResult r = outcomes.reconcile(200);
        quality.refreshGauges();
        return r;
    }
}
