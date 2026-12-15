package com.example.backend.platform;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/support-access")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Accès support", description = "Lecture d'une agence, motivée et limitée dans le temps")
public class SupportAccessController {

    public record OpenRequest(String orgId, String reason) {}

    private final SupportAccessService access;

    public SupportAccessController(SupportAccessService access) {
        this.access = access;
    }

    @PostMapping
    @Operation(summary = "Ouvrir un accès de 60 minutes, en lecture seule")
    @PlatformAction(value = "SUPPORT_OPENED", org = "#body.orgId()", reason = "#body.reason()")
    public ResponseEntity<SupportAccessService.View> open(@RequestBody OpenRequest body) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(access.open(body.orgId(), body.reason()));
    }

    @GetMapping("/current")
    @Operation(summary = "Accès en cours, 204 sans accès")
    public ResponseEntity<SupportAccessService.View> current() {
        return access.current()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/close")
    @Operation(summary = "Fermer l'accès en cours")
    @PlatformAction(value = "SUPPORT_CLOSED", org = "#result.orgId()")
    public SupportAccessService.View close() {
        return access.close();
    }
}
