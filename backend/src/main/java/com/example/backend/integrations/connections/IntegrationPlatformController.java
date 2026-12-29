package com.example.backend.integrations.connections;

import com.example.backend.platform.PlatformAction;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Applications pour toutes les agences : suspension et accès anticipé (équipe Atlas, SF-15). */
@RestController
@RequestMapping("/api/v1/admin/integrations")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Platform integrations")
public class IntegrationPlatformController {

    public record SuspendedRequest(boolean suspended) {}

    public record EarlyAccessRequest(boolean earlyAccess) {}

    public record TesterRequest(String email) {}

    private final IntegrationPlatformService service;

    public IntegrationPlatformController(IntegrationPlatformService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Applications, their platform state and number of open connections")
    public List<IntegrationPlatformService.AppStatusView> apps() {
        return service.apps();
    }

    @GetMapping("/events")
    @Operation(summary = "Technical journal of connections, newest first (no token, no content)")
    public org.springframework.data.domain.Page<IntegrationPlatformService.EventView> events(
            @RequestParam(required = false) String product,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String orgId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.events(
                provider == null || provider.isBlank() ? null : IntegrationApps.provider(provider),
                product == null || product.isBlank() ? null : IntegrationApps.product(product),
                orgId,
                org.springframework.data.domain.PageRequest.of(
                        Math.max(0, page), Math.clamp(size, 1, 200)));
    }

    @PutMapping("/{product}/{provider}/suspended")
    @PlatformAction(
            value = "INTEGRATION_SUSPENDED",
            target = "#product + '/' + #provider",
            reason = "#body.suspended() ? 'suspendue' : 'rouverte'")
    @Operation(summary = "Suspend or reopen an application for every agency")
    public Map<String, Object> suspend(
            @PathVariable String product,
            @PathVariable String provider,
            @RequestBody SuspendedRequest body) {
        int touched =
                service.suspend(
                        IntegrationApps.provider(provider),
                        IntegrationApps.product(product),
                        body.suspended());
        return Map.of("suspended", body.suspended(), "connections", touched);
    }

    @PutMapping("/{product}/{provider}/early-access")
    @PlatformAction(
            value = "INTEGRATION_EARLY_ACCESS",
            target = "#product + '/' + #provider",
            reason = "#body.earlyAccess() ? 'testeurs seulement' : 'ouverte à tous'")
    @Operation(summary = "Reserve an application to registered testers, or open it")
    public IntegrationPlatformService.AppStatusView earlyAccess(
            @PathVariable String product,
            @PathVariable String provider,
            @RequestBody EarlyAccessRequest body) {
        return service.earlyAccess(
                IntegrationApps.provider(provider),
                IntegrationApps.product(product),
                body.earlyAccess());
    }

    @GetMapping("/{product}/{provider}/testers")
    @Operation(summary = "Registered testers of an application")
    public List<IntegrationPlatformService.TesterView> testers(
            @PathVariable String product, @PathVariable String provider) {
        return service.testers(
                IntegrationApps.provider(provider), IntegrationApps.product(product));
    }

    @PostMapping("/{product}/{provider}/testers")
    @ResponseStatus(HttpStatus.CREATED)
    @PlatformAction(value = "INTEGRATION_TESTER_ADDED", target = "#product + '/' + #provider")
    @Operation(summary = "Register a tester (100 at most while the editor has not verified)")
    public IntegrationPlatformService.TesterView addTester(
            @PathVariable String product,
            @PathVariable String provider,
            @RequestBody TesterRequest body) {
        return service.addTester(
                IntegrationApps.provider(provider),
                IntegrationApps.product(product),
                body == null ? null : body.email());
    }

    @DeleteMapping("/{product}/{provider}/testers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PlatformAction(value = "INTEGRATION_TESTER_REMOVED", target = "#product + '/' + #provider")
    @Operation(summary = "Remove a tester")
    public void removeTester(
            @PathVariable String product, @PathVariable String provider, @PathVariable Long id) {
        service.removeTester(
                IntegrationApps.provider(provider), IntegrationApps.product(product), id);
    }
}
