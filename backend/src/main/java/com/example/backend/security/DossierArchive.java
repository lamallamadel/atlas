package com.example.backend.security;

/**
 * Dossiers archivés : « supprimer » un dossier l'archive, rien n'est effacé. Il disparaît des
 * écrans avec tout ce qui s'y rattache (rendez-vous, tâches, messages, documents…) et revient en
 * entier quand l'administrateur le restaure.
 *
 * <p>Les conditions sont posées par {@code @SQLRestriction} : elles valent aussi pour les travaux
 * de fond et les chargements par identifiant. Le SQL natif doit exclure lui-même les dossiers dont
 * {@code archived_at} est rempli. Restent lisibles : les consentements et leur journal (un refus
 * vaut pour la personne), le journal d'audit et les messages sortants déjà en file.
 */
public final class DossierArchive {

    public static final String DOSSIER = "archived_at IS NULL";

    private static final String ARCHIVED =
            "(SELECT dar.id FROM dossier dar WHERE dar.archived_at IS NOT NULL)";

    /** Entité rattachée à un dossier par {@code dossier_id}. */
    public static final String CHILD = "(dossier_id IS NULL OR dossier_id NOT IN " + ARCHIVED + ")";

    /** Table générique ({@code entity_type}, {@code entity_id}). */
    public static final String TYPED =
            "(entity_type <> 'DOSSIER' OR entity_id NOT IN " + ARCHIVED + ")";

    private DossierArchive() {}
}
