package com.example.backend.platform;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Accueil (plateforme)", description = "Ce qui attend l'équipe Atlas, et les réglages")
public class PlatformHomeController {

    private final PlatformTodoService todo;
    private final PlatformSettingsStatus settings;

    public PlatformHomeController(PlatformTodoService todo, PlatformSettingsStatus settings) {
        this.todo = todo;
        this.settings = settings;
    }

    @GetMapping("/api/v1/admin/todo")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','MODERATOR')")
    @Operation(summary = "À traiter, l'attente la plus ancienne d'abord ; selon le rôle")
    public PlatformTodoService.Todo todo() {
        return todo.todo();
    }

    @GetMapping("/api/v1/admin/settings-status")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Réglages du serveur remplis ou manquants, sans leur valeur")
    public List<PlatformSettingsStatus.Setting> settings() {
        return settings.list();
    }
}
