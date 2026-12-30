package com.example.backend.entitlement;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Module non inclus pour l'agence : 403, avec la clé du module. */
public class FeatureDisabledException extends ResponseStatusException {

    private final Feature feature;

    public FeatureDisabledException(Feature feature) {
        this(
                feature,
                "FEATURE_DISABLED: le module « "
                        + feature.label()
                        + " » n'est pas activé pour votre agence ("
                        + feature.key()
                        + ").");
    }

    private FeatureDisabledException(Feature feature, String message) {
        super(HttpStatus.FORBIDDEN, message);
        this.feature = feature;
    }

    /** Module hors du niveau de l'agence (grille du 2026-12-29). */
    public static FeatureDisabledException notInPlan(
            Feature feature, com.example.backend.billing.Plan minimum) {
        return new FeatureDisabledException(
                feature,
                "PLAN_UPGRADE_REQUIRED: « "
                        + feature.label()
                        + " » est inclus à partir du niveau "
                        + (minimum == null ? "supérieur" : minimum.label())
                        + " ("
                        + feature.key()
                        + "). L'administrateur change de niveau dans Paramètres → Abonnement.");
    }

    public Feature getFeature() {
        return feature;
    }
}
