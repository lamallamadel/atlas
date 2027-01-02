package com.example.backend.portal.assistant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Réglages de l'assistant du portail tenus par le serveur.
 *
 * <ul>
 *   <li>{@code atlas.portal-assistant.enabled} (coupé par défaut) : coupe-circuit de tout le
 *       serveur. Coupé, la fenêtre n'apparaît nulle part et le passage de main répond 404.
 *   <li>{@code atlas.portal-assistant.daily-cap} : plafond de conversations par jour du portail
 *       commun (SF-33, EX-AGT-040), valeur de départ tant que l'équipe Atlas n'a rien enregistré.
 *       Le plafond d'une agence, sur son domaine, est réglé par son administrateur dans l'écran
 *       Agents IA.
 * </ul>
 *
 * <p>L'interrupteur et le plafond du portail commun se règlent à l'écran de l'équipe Atlas : voir
 * {@link PortalAssistantCommonSettings} (SF-33, EX-AGT-110).
 */
@Component
public class PortalAssistantSettings {

    public static final int DAILY_CAP_DEFAULT = 1500;

    private volatile boolean enabled;
    private volatile int dailyCap;

    public PortalAssistantSettings(
            @Value("${atlas.portal-assistant.enabled:false}") boolean enabled,
            @Value("${atlas.portal-assistant.daily-cap:" + DAILY_CAP_DEFAULT + "}") int dailyCap) {
        this.enabled = enabled;
        this.dailyCap = Math.max(dailyCap, 0);
    }

    public boolean enabled() {
        return enabled;
    }

    /** Fenêtres par jour, au plus, sur le portail commun ; 0 = aucune fenêtre. */
    public int dailyCap() {
        return dailyCap;
    }

    /** Pour les tests. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Pour les tests. */
    public void setDailyCap(int dailyCap) {
        this.dailyCap = Math.max(dailyCap, 0);
    }
}
