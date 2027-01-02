package com.example.backend.platform;

import com.example.backend.portal.assistant.PortalAssistantCommonSettings;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Assistant du portail commun, piloté par l'équipe Atlas (SF-33, EX-AGT-110) : interrupteur,
 * plafond de conversations par jour, budget d'IA du mois. Chaque changement est noté au journal de
 * la plateforme, avec les seules valeurs changées.
 *
 * <p>Réservé à {@code SUPER_ADMIN} : un administrateur d'agence, un modérateur, un comptable
 * reçoivent 403. Les agences règlent leur propre assistant dans leur écran Agents IA.
 */
@RestController
@RequestMapping("/api/v1/admin/portal-assistant")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlatformPortalAssistantController {

    private final PortalAssistantCommonSettings settings;

    public PlatformPortalAssistantController(PortalAssistantCommonSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    public PortalAssistantCommonSettings.Current current() {
        return settings.current();
    }

    @PutMapping
    @PlatformAction(value = "PORTAL_ASSISTANT_SET", org = "'PLATFORM'", target = "#body?.summary()")
    public PortalAssistantCommonSettings.Current change(
            @RequestBody PortalAssistantCommonSettings.Change body) {
        return settings.change(body);
    }
}
