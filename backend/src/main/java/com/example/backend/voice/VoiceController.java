package com.example.backend.voice;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Réglage de la téléphonie (administrateur) et appels lancés depuis un dossier. */
@RestController
@Tag(name = "Voice (Twilio)")
public class VoiceController {

    private final VoiceService service;

    public VoiceController(VoiceService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/integrations/voice/config")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public VoiceService.ConfigView config() {
        return service.config();
    }

    @PutMapping("/api/v1/integrations/voice/config")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Save the agency's Twilio account and number (checked at Twilio first)")
    public VoiceService.ConfigView save(@RequestBody VoiceService.ConfigUpdate body) {
        return service.save(body);
    }

    @DeleteMapping("/api/v1/integrations/voice/config")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove() {
        service.remove();
    }

    @GetMapping("/api/v1/voice-calls/availability")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public VoiceService.Availability availability() {
        return service.availability();
    }

    @PostMapping("/api/v1/dossiers/{id}/calls/dial")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Call the client through the agency's number: the agent's phone rings first")
    public VoiceService.CallView dial(@PathVariable Long id) {
        return service.dial(id);
    }

    @GetMapping("/api/v1/voice-calls/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public VoiceService.CallView get(@PathVariable Long id) {
        return service.get(id);
    }
}
