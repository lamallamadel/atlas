package com.example.backend.entitlement;

import java.util.Arrays;
import java.util.Optional;

/**
 * Catalogue des modules d'une agence (spec {@code 05_feature_flags_plans.md}). Les clés {@code
 * core.*} sont le socle : toujours actives. Les autres sont activées par défaut, sauf celles que
 * liste {@code atlas.features.off-by-default} (Coop habitat, Atlas Meeting, deux des agents IA de
 * SF-33, le financement et la solvabilité des dossiers ; l'API publique en est sortie avec SF-20,
 * lot 3.5, EX-API-017) ; le super-admin les active ou les désactive agence par agence (table {@code
 * feature_flag}). Celles marquées {@code enforced} sont bloquées côté API ({@link RequiresFeature})
 * quand elles sont désactivées.
 */
public enum Feature {
    CORE_IDENTITY("core.identity", "Identité et rôles", false),
    CORE_ANNONCE("core.annonce", "Annonces", false),
    CORE_SEARCH("core.search", "Recherche", false),
    CORE_DOSSIER("core.dossier", "Dossiers (CRM)", false),
    CORE_RDV("core.rdv", "Rendez-vous", false),
    CORE_TIMELINE("core.timeline", "Messages et fil d'activité", false),
    CORE_AUDIT("core.audit", "Audit", false),
    CORE_CONSENT("core.consent", "Consentements", false),

    MODULE_TRUST_BASIC("module.trust.basic", "Confiance : doublons et modération", false),
    MODULE_NEUF("module.neuf", "Neuf : programmes et lots", true),
    MODULE_COOP_HABITAT("module.coop_habitat", "Coop habitat", true),
    MODULE_MANDATE_MARKETPLACE("module.mandate_marketplace", "Bourse aux mandats", true),
    MODULE_LEAD_AUTO_ACK(
            "module.lead_auto_ack", "Accusé de réception automatique des contacts", false),
    MODULE_WIN_LOSS("module.win_loss", "Analyse des dossiers gagnés et perdus", true),
    MODULE_JOURNEY("module.journey", "Parcours des dossiers (entonnoir par cohorte)", true),
    MODULE_VISIT_BOOKING("module.visit_booking", "Réservation de visites en ligne", true),
    MODULE_CLOSING(
            "module.closing", "Dernier kilomètre : conditions suspensives et compromis", true),
    MODULE_NEXT_ACTIONS("module.next_actions", "Suggestions d'action sur les dossiers", true),
    MODULE_ASSISTANT("module.assistant", "Assistant Atlas IA", true),
    MODULE_CONVERSION_SCORE(
            "module.conversion_score", "Chances de conclure (modèle de conversion)", true),
    MODULE_MEETING("module.meeting", "Atlas Meeting : réunions d'équipe et absences", true),
    /**
     * Financement de l'acquéreur et solvabilité du locataire (SF-03 EX-CRM-064 à 069) : données
     * personnelles financières, fermées tant que la finalité et la durée de conservation ne sont
     * pas validées (loi 09-08). Module gardé ({@link #guarded()}) : l'oublier dans {@code
     * atlas.features.off-by-default} ne l'ouvre pas.
     */
    MODULE_DOSSIER_FINANCE(
            "module.dossier_finance",
            "Financement de l'acquéreur et solvabilité du locataire",
            true),
    /**
     * Agents IA (SF-33) : une clé par agent IA, coupée par défaut ({@code
     * atlas.features.off-by-default}) tant que son lot n'est pas livré ; la diffusion des annonces
     * et l'estimation du bien sont ouvertes. Module ouvert ou non, seul l'administrateur de
     * l'agence allume l'agent IA ({@code agents/AgentsService}).
     */
    MODULE_AGENT_PORTAL("module.agent.portal", "Agent IA : assistant du portail", true),
    MODULE_AGENT_FOLLOW_UP("module.agent.follow_up", "Agent IA : suivi des leads", true),
    MODULE_AGENT_VALUATION("module.agent.valuation", "Agent IA : estimation du bien", true),
    MODULE_AGENT_SYNDICATION("module.agent.syndication", "Agent IA : diffusion des annonces", true),

    ADDON_EXPORT("addon.export", "Export des leads", true),
    ADDON_ESIGN("addon.esign", "Signature électronique", true),
    /**
     * Lecture des dossiers par clé d'API et webhooks sortants. Les flux Mubawab et Avito, qui
     * passent aussi par une clé, n'en dépendent pas.
     */
    ADDON_PUBLIC_API("addon.public_api", "API publique : dossiers et webhooks", true),
    /** Assistants externes (Claude, ChatGPT) reliés à l'agence par le serveur MCP (SF-29). */
    ADDON_MCP("addon.mcp", "Connexion à Claude et ChatGPT (MCP)", true),
    ADDON_REPORTING_PLUS("addon.reporting_plus", "Reporting avancé", false),
    ADDON_INTEGRATIONS("addon.integrations", "Intégrations", true);

    private final String key;
    private final String label;
    private final boolean enforced;

    Feature(String key, String label, boolean enforced) {
        this.key = key;
        this.label = label;
        this.enforced = enforced;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    /** Bloqué côté API quand désactivé. */
    public boolean enforced() {
        return enforced;
    }

    /**
     * Module gardé (SF-03 R-CRM-26) : sans ligne {@code feature_flag}, il reste fermé tant que sa
     * clé n'est pas écrite dans {@code atlas.features.guarded-open}. Le retirer de la liste des
     * modules coupés par défaut, ou remplacer cette liste, ne suffit pas à l'ouvrir.
     */
    public boolean guarded() {
        return this == MODULE_DOSSIER_FINANCE;
    }

    /** Socle : ne peut pas être désactivé. */
    public boolean core() {
        return key.startsWith("core.");
    }

    public static Optional<Feature> fromKey(String key) {
        return Arrays.stream(values()).filter(f -> f.key.equals(key)).findFirst();
    }
}
