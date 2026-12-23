package com.example.backend.assistant;

/** Tâches programmées d'Atlas IA (étape 4), à heure fixe, heure du Maroc. */
public enum AssistantScheduleKind {
    BRIEF(
            "Brief du matin",
            "Vos rendez-vous, relances, nouveaux dossiers et tâches en retard du jour, en une page.",
            "En semaine à 8 h 00",
            AssistantSkill.BRIEF_DU_MATIN,
            false),
    VISITES(
            "Préparer mes visites",
            "Le client, le bien, ce qui a été dit et ce qu’il reste à savoir, avant chaque rendez-vous.",
            "1 h avant chaque rendez-vous",
            AssistantSkill.PREPARER_VISITE,
            false),
    RELANCES(
            "Relances en retard",
            "Les clients sans nouvelles depuis 3 jours, avec un lien vers chaque dossier.",
            "En semaine à 18 h 00",
            AssistantSkill.MES_RELANCES,
            false),
    SEMAINE(
            "Ma semaine en chiffres",
            "Dossiers reçus, gagnés et perdus, rendez-vous faits ; comparés à la semaine d’avant.",
            "Le lundi à 9 h 00",
            AssistantSkill.SEMAINE_EN_CHIFFRES,
            true);

    private final String label;
    private final String description;
    private final String when;
    private final AssistantSkill skill;
    private final boolean managersOnly;

    AssistantScheduleKind(
            String label,
            String description,
            String when,
            AssistantSkill skill,
            boolean managersOnly) {
        this.label = label;
        this.description = description;
        this.when = when;
        this.skill = skill;
        this.managersOnly = managersOnly;
    }

    /** Ce que le message WhatsApp annonce : « Bonjour Nadia, {label} est prêt dans Atlas IA ». */
    public String whatsappLabel() {
        return switch (this) {
            case BRIEF -> "votre brief du matin";
            case VISITES -> "la préparation de votre prochaine visite";
            case RELANCES -> "la liste de vos relances en retard";
            case SEMAINE -> "votre semaine en chiffres";
        };
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public String when() {
        return when;
    }

    /** Compétence dont la tâche dépend : coupée par l'administrateur, la tâche ne part plus. */
    public AssistantSkill skill() {
        return skill;
    }

    public boolean managersOnly() {
        return managersOnly;
    }
}
