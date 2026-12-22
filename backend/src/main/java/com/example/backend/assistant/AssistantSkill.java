package com.example.backend.assistant;

/**
 * Compétences d'Atlas IA (étape 3). L'administrateur les active pour l'agence (toutes le sont par
 * défaut). Une compétence est un point d'entrée sur l'accueil ; certaines ouvrent aussi un outil au
 * modèle, qui disparaît quand elle est coupée.
 */
public enum AssistantSkill {
    BRIEF_DU_MATIN(
            "Brief du matin",
            "Les visites, relances et nouveaux dossiers du jour.",
            "Fais-moi le brief du jour : mes visites d'aujourd'hui, les clients à relancer et les"
                    + " nouveaux dossiers.",
            "sun",
            false,
            null),
    MES_RELANCES(
            "Mes relances",
            "Les clients à relancer, avec un message proposé pour chacun.",
            "Quels clients dois-je relancer ? Propose un message WhatsApp pour chacun.",
            "clock",
            false,
            "mes_relances"),
    PREPARER_VISITE(
            "Préparer une visite",
            "Le client, le bien, l’historique et les questions à poser.",
            "Prépare ma prochaine visite : le client, le bien, l'historique et les questions à"
                    + " poser.",
            "calendar",
            false,
            null),
    RESUMER_DOSSIER(
            "Résumer un dossier",
            "Où en est le dossier, ce qui bloque, la prochaine étape.",
            "Résume ce dossier : où il en est, ce qui bloque et la prochaine étape.",
            "folder",
            false,
            null),
    REDIGER_MESSAGE(
            "Rédiger un message",
            "Un WhatsApp au client, envoyé seulement après votre confirmation.",
            "Rédige un message WhatsApp de relance pour ce client.",
            "whatsapp",
            false,
            "proposer_whatsapp"),
    BIENS_POUR_CLIENT(
            "Biens pour un client",
            "Les annonces qui correspondent aux critères du dossier.",
            "Quels biens correspondent à ce client ?",
            "building",
            false,
            "biens_pour_client"),
    SEMAINE_EN_CHIFFRES(
            "Ma semaine en chiffres",
            "Les chiffres de Rapports sur 7 jours, expliqués en quelques lignes.",
            "Donne-moi les chiffres de l'agence des 7 derniers jours et ce qu'il faut en retenir.",
            "chart",
            true,
            "chiffres_agence");

    private final String label;
    private final String description;
    private final String prompt;
    private final String icon;
    private final boolean managersOnly;
    private final String tool;

    AssistantSkill(
            String label,
            String description,
            String prompt,
            String icon,
            boolean managersOnly,
            String tool) {
        this.label = label;
        this.description = description;
        this.prompt = prompt;
        this.icon = icon;
        this.managersOnly = managersOnly;
        this.tool = tool;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public String prompt() {
        return prompt;
    }

    public String icon() {
        return icon;
    }

    /** Montrée aux managers et à l'administrateur seulement (chiffres de l'agence). */
    public boolean managersOnly() {
        return managersOnly;
    }

    /** Outil du modèle ouvert par cette compétence, ou null. */
    public String tool() {
        return tool;
    }
}
