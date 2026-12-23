package com.example.backend.llm;

import com.example.backend.platform.PlatformAction;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fournisseur par défaut de la plateforme (SF-29, EX-IAF-001). Chaque changement est noté au
 * journal ; la clé n'entre pas dans l'expression du journal.
 */
@RestController
@RequestMapping("/api/v1/admin/llm/platform")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class LlmPlatformController {

    private final LlmProviderService service;

    public LlmPlatformController(LlmProviderService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<LlmProviderView> current() {
        return service
                .current(LlmProviderConfig.PLATFORM_ORG)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    @PlatformAction(value = "LLM_PLATFORM_SET", org = "'PLATFORM'")
    public LlmProviderView save(@RequestBody LlmProviderService.SaveRequest body) {
        return service.save(LlmProviderConfig.PLATFORM_ORG, LlmProviderController.actor(), body);
    }
}
