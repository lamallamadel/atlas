package com.example.backend.portal;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alertes WhatsApp du portail, sans compte (public, comme le reste de {@code /api/v1/portal}). Le
 * jeton de l'alerte, envoyé dans chaque message, sert de lien de gestion.
 */
@RestController
@RequestMapping("/api/v1/portal/alerts")
public class PortalAlertController {

    private final PortalAlertService alerts;

    public PortalAlertController(PortalAlertService alerts) {
        this.alerts = alerts;
    }

    /** Texte du consentement affiché sous le formulaire (conservé tel quel avec l'alerte). */
    @GetMapping("/consent")
    public java.util.Map<String, String> consent() {
        return java.util.Map.of("text", PortalAlertService.CONSENT_TEXT);
    }

    @PostMapping
    public PortalAlertService.AlertView create(@RequestBody PortalAlertService.CreateRequest body) {
        return alerts.create(body);
    }

    @GetMapping("/{token}")
    public PortalAlertService.AlertView get(@PathVariable String token) {
        return alerts.get(token);
    }

    @DeleteMapping("/{token}")
    public PortalAlertService.AlertView stop(@PathVariable String token) {
        return alerts.stop(token);
    }
}
