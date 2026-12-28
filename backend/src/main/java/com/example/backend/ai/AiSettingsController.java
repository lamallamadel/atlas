package com.example.backend.ai;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Accord et réglages d'IA de l'agence. Le manager lit, l'administrateur écrit. */
@RestController
@RequestMapping("/api/v1/integrations/llm/agency/settings")
public class AiSettingsController {

    private final AiSettings settings;

    public AiSettingsController(AiSettings settings) {
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    public AiSettings.View view() {
        return settings.view();
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public AiSettings.View save(@RequestBody AiSettings.Change body) {
        return settings.save(body);
    }

    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN')")
    public AiSettings.View switchOff() {
        return settings.switchOff();
    }
}
