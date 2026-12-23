package com.example.backend.llm;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Fournisseur d'IA de l'agence (SF-29, EX-IAF-002/003). Le manager lit, l'administrateur écrit. */
@RestController
@RequestMapping("/api/v1/integrations/llm/agency")
public class LlmProviderController {

    private final LlmProviderService service;

    public LlmProviderController(LlmProviderService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public ResponseEntity<LlmProviderView> current() {
        return service
                .current(TenantContext.getOrgId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public LlmProviderView save(@RequestBody LlmProviderService.SaveRequest body) {
        return service.save(TenantContext.getOrgId(), actor(), body);
    }

    @PostMapping("/test")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> test(@RequestBody LlmProviderService.SaveRequest body) {
        service.test(body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> resetToDefault() {
        service.resetToDefault(TenantContext.getOrgId());
        return ResponseEntity.noContent().build();
    }

    static String actor() {
        return CurrentUser.id().orElse("inconnu");
    }
}
