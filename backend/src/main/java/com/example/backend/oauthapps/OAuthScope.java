package com.example.backend.oauthapps;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Portées qu'une application peut demander (SF-28 § 8, D-OAU-03). Le nom est celui du « client
 * scope » Keycloak, créé par {@code infra/scripts/keycloak-realm-hardening.sh}.
 */
public enum OAuthScope {
    DOSSIERS_READ("dossiers.read", "Lire et chercher vos dossiers"),
    DOSSIERS_WRITE("dossiers.write", "Créer des leads et ajouter des notes à vos dossiers"),
    DOSSIERS_ASSIGN("dossiers.assign", "Voir l'équipe et confier un dossier à un membre"),
    ANNONCES_READ("annonces.read", "Lire les annonces de l'agence"),
    APPOINTMENTS_READ("appointments.read", "Lire les rendez-vous"),
    APPOINTMENTS_WRITE("appointments.write", "Créer des rendez-vous"),
    TASKS_WRITE("tasks.write", "Créer des tâches"),
    REPORTS_READ("reports.read", "Lire les chiffres de l'agence"),
    WEBHOOKS_MANAGE("webhooks.manage", "Recevoir les événements que ses autres accès permettent"),
    OFFLINE_ACCESS("offline_access", "Rester connectée sans vous redemander votre accord");

    private final String value;
    private final String label;

    OAuthScope(String value, String label) {
        this.value = value;
        this.label = label;
    }

    public String value() {
        return value;
    }

    public String label() {
        return label;
    }

    /** Portée des seules connexions d'assistant (SF-29) : aucune route de l'API ne s'en sert. */
    public boolean assistantOnly() {
        return this == APPOINTMENTS_WRITE
                || this == TASKS_WRITE
                || this == REPORTS_READ
                || this == DOSSIERS_ASSIGN;
    }

    public static Optional<OAuthScope> of(String value) {
        return Arrays.stream(values()).filter(s -> s.value.equals(value)).findFirst();
    }

    /** Lit une liste séparée par des virgules ou des espaces ; une portée inconnue est ignorée. */
    public static Set<OAuthScope> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split("[,\\s]+"))
                .map(OAuthScope::of)
                .flatMap(Optional::stream)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public static String join(Set<OAuthScope> scopes) {
        return scopes.stream().map(OAuthScope::value).collect(Collectors.joining(","));
    }
}
