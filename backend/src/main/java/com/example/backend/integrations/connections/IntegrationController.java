package com.example.backend.integrations.connections;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Socle des intégrations, côté agence (SF-15 § 8). Aucune réponse ne contient de jeton. */
@RestController
@RequiresFeature(Feature.ADDON_INTEGRATIONS)
@Tag(name = "Integrations")
public class IntegrationController {

    public record AllowedRequest(Boolean allowed, Boolean confirm) {}

    private final IntegrationConnectionService connectionsService;
    private final IntegrationCatalogService catalog;

    public IntegrationController(
            IntegrationConnectionService connectionsService, IntegrationCatalogService catalog) {
        this.connectionsService = connectionsService;
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/integrations/catalog")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Applications offered, with the caller's and the agency's connection")
    public List<IntegrationCatalogService.AppView> catalog() {
        return catalog.catalog();
    }

    @PostMapping("/api/v1/integrations/{product}/{provider}/connect")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Start linking an application: returns the editor's consent URL")
    public Map<String, String> connect(
            @PathVariable String product, @PathVariable String provider) {
        IntegrationProduct p = IntegrationApps.product(product);
        return Map.of(
                "authorizationUrl",
                connectionsService.start(
                        p, IntegrationApps.provider(provider), IntegrationApps.scopeOf(p)));
    }

    @DeleteMapping("/api/v1/integrations/connections/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Disconnect: revoke at the editor, erase tokens; purge=true also erases")
    public void disconnect(
            @PathVariable Long id, @RequestParam(defaultValue = "false") boolean purge) {
        connectionsService.disconnect(id, purge);
    }

    @PostMapping("/api/v1/integrations/connections/{id}/sync")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Ask for a synchronisation now")
    public void sync(@PathVariable Long id) {
        connectionsService.requestSync(id);
    }

    @GetMapping("/api/v1/integrations/members")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Members' connections and their state, without accounts or content")
    public IntegrationCatalogService.MembersView members() {
        return catalog.members();
    }

    @GetMapping("/api/v1/integrations/settings")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(summary = "Applications allowed or forbidden for the agency")
    public List<IntegrationCatalogService.SettingView> settings() {
        return catalog.settings();
    }

    /**
     * Interdire une application qui a des connexions ouvertes demande une confirmation : sans
     * {@code confirm}, 409 avec le nombre de connexions qui seront fermées.
     */
    @PutMapping("/api/v1/integrations/settings/{product}/{provider}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Allow or forbid an application for the agency's members")
    public ResponseEntity<Map<String, Object>> setAllowed(
            @PathVariable String product,
            @PathVariable String provider,
            @RequestBody AllowedRequest body) {
        if (body == null || body.allowed() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("code", "ALLOWED_REQUIRED", "message", "allowed attendu."));
        }
        IntegrationProduct p = IntegrationApps.product(product);
        IntegrationProvider v = IntegrationApps.provider(provider);
        if (!body.allowed() && !Boolean.TRUE.equals(body.confirm())) {
            long affected = catalog.activeConnections(v, p);
            if (affected > 0) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(
                                Map.of(
                                        "code",
                                        "CONFIRMATION_REQUIRED",
                                        "affected",
                                        affected,
                                        "message",
                                        affected
                                                + " connexion(s) à "
                                                + IntegrationApps.label(v, p)
                                                + " seront fermées."));
            }
        }
        int closed = connectionsService.setAllowed(v, p, body.allowed());
        return ResponseEntity.ok(Map.of("allowed", body.allowed(), "closed", closed));
    }
}
