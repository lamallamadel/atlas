package com.example.backend.billing;

import com.example.backend.entitlement.Feature;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Niveau minimal de chaque module (répartition des fonctions validée le 2026-12-29, SF-08). Un
 * module absent de la table est dans tous les niveaux. Le réglage du super-admin ({@code
 * feature_flag}) s'ajoute : un module doit être inclus dans le niveau et allumé pour l'agence.
 *
 * <p>Les fonctions de la grille qui n'ont pas encore de module ne sont pas contrôlées ici : espace
 * client, logo et couleurs, domaine propre, appels Twilio, rôles manager et comptable, « mes
 * dossiers seulement », compte réseau, journal d'audit, applications privées OAuth.
 */
public final class PlanFeatures {

    private PlanFeatures() {}

    private static final Map<Feature, Plan> MINIMUM = new EnumMap<>(Feature.class);

    static {
        // Agence : ce qui fait gagner du temps à une équipe.
        MINIMUM.put(Feature.MODULE_VISIT_BOOKING, Plan.AGENCE);
        MINIMUM.put(Feature.MODULE_CLOSING, Plan.AGENCE);
        MINIMUM.put(Feature.MODULE_WIN_LOSS, Plan.AGENCE);
        MINIMUM.put(Feature.MODULE_NEXT_ACTIONS, Plan.AGENCE);
        MINIMUM.put(Feature.MODULE_CONVERSION_SCORE, Plan.AGENCE);
        MINIMUM.put(Feature.ADDON_PUBLIC_API, Plan.AGENCE);
        MINIMUM.put(Feature.ADDON_MCP, Plan.AGENCE);
        // Agents IA (SF-33). Estimation du bien : D-AGT-09, arrêtée le 2027-01-01. Suivi des leads
        // :
        // D-AGT-09 reste une proposition. L'assistant du portail et la diffusion des annonces sont
        // dans tous les niveaux. Pendant l'essai, l'estimation marche sans IA générative
        // (EX-AGT-128, AgentsService).
        MINIMUM.put(Feature.MODULE_AGENT_FOLLOW_UP, Plan.AGENCE);
        MINIMUM.put(Feature.MODULE_AGENT_VALUATION, Plan.AGENCE);
        // Premium : l'image propre de l'agence et l'analyse fine.
        MINIMUM.put(Feature.MODULE_JOURNEY, Plan.PREMIUM);
        MINIMUM.put(Feature.MODULE_NEUF, Plan.PREMIUM);
        // Réseau : ce qui sert plusieurs équipes ou coûte un serveur.
        MINIMUM.put(Feature.MODULE_MEETING, Plan.RESEAU);
    }

    /** Niveau à partir duquel le module est inclus ; vide = tous les niveaux. */
    public static Optional<Plan> minimum(Feature feature) {
        return Optional.ofNullable(MINIMUM.get(feature));
    }

    public static boolean includes(Plan plan, Feature feature) {
        Plan min = MINIMUM.get(feature);
        return min == null || (plan != null && plan.includes(min));
    }
}
