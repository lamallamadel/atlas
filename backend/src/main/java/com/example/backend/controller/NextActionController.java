package com.example.backend.controller;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.learning.NextActionService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Suggestions d'action sur les dossiers (phase 2) : affichage, retour de l'agent, mesure, mode. */
@RestController
@RequestMapping("/api/v1/next-actions")
@RequiresFeature(Feature.MODULE_NEXT_ACTIONS)
@Tag(name = "Next actions", description = "Suggestions d'action fondées sur les dossiers clos")
public class NextActionController {

    private final NextActionService service;

    public NextActionController(NextActionService service) {
        this.service = service;
    }

    public record FeedbackBody(String value) {}

    public record ModeBody(NextActionService.Mode mode) {}

    /** Suggestions ouvertes d'un dossier ; vide tant que l'agence est en observation. */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    public List<NextActionService.NextAction> forDossier(@RequestParam Long dossierId) {
        return service.forDossier(dossierId, LocalDateTime.now());
    }

    @PostMapping("/{id}/feedback")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    public ResponseEntity<Void> feedback(@PathVariable Long id, @RequestBody FeedbackBody body) {
        service.feedback(id, body == null ? null : body.value());
        return ResponseEntity.noContent().build();
    }

    /** Mesure des règles : que deviennent les dossiers corrigés, et les autres. */
    @GetMapping("/report")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public NextActionService.Report report(@RequestParam(defaultValue = "12") int months) {
        return service.report(months);
    }

    @PutMapping("/mode")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public NextActionService.Report mode(@RequestBody ModeBody body) {
        return service.setMode(body.mode());
    }
}
