package com.example.backend.calendar;

import com.example.backend.integrations.connections.IntegrationConnectionService;
import com.example.backend.integrations.connections.OAuthBrowserCookie;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Agenda Google ou Outlook du membre connecté. */
@RestController
@Tag(name = "Calendar sync")
public class CalendarController {

    private final CalendarSyncService service;
    private final IntegrationConnectionService integrations;

    public CalendarController(
            CalendarSyncService service, IntegrationConnectionService integrations) {
        this.service = service;
        this.integrations = integrations;
    }

    @GetMapping("/api/v1/calendar")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Connection state of the caller's calendar, and the providers offered")
    public CalendarSyncService.Status status() {
        return service.status();
    }

    @PostMapping("/api/v1/calendar/connect/{provider}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Start the OAuth connection: returns the provider's authorization URL")
    public Map<String, String> connect(@PathVariable String provider) {
        return Map.of("authorizationUrl", service.start(provider));
    }

    @PostMapping("/api/v1/calendar/sync")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Synchronise now: push appointments, read busy times")
    public CalendarSyncService.Status sync() {
        return service.syncMine();
    }

    @DeleteMapping("/api/v1/calendar")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Disconnect: events pushed by Atlas are removed from the calendar")
    public void disconnect() {
        service.disconnect();
    }

    /** Ancienne adresse de retour du fournisseur, traitée par le socle ; retirée au lot 1.6. */
    @GetMapping("/api/v1/portal/calendar/oauth/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @CookieValue(name = OAuthBrowserCookie.NAME, required = false) String browser,
            HttpServletResponse response) {
        String back = service.callback(code, state, error, browser);
        OAuthBrowserCookie.clear(response, integrations.secureCookie());
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(back)).build();
    }
}
