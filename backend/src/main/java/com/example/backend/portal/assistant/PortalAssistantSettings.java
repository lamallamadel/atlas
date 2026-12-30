package com.example.backend.portal.assistant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Interrupteur de l'assistant du portail ({@code atlas.portal-assistant.enabled}, coupé par
 * défaut). Coupé, la fenêtre n'apparaît pas et le passage de main répond 404.
 */
@Component
public class PortalAssistantSettings {

    private volatile boolean enabled;

    public PortalAssistantSettings(
            @Value("${atlas.portal-assistant.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    /** Pour les tests. */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
