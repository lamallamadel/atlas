package com.example.backend.platform;

import com.example.backend.platform.PlatformOrganizationController.ReasonRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Demandes d'agence", description = "Dépôt public et décision de l'équipe Atlas")
public class AgencyRequestController {

    private final AgencyRequestService requests;

    public AgencyRequestController(AgencyRequestService requests) {
        this.requests = requests;
    }

    @PostMapping("/api/v1/portal/agency-requests")
    @Operation(summary = "Demander l'ouverture d'une agence (public)")
    public ResponseEntity<Void> submit(@RequestBody AgencyRequestService.Submission body) {
        requests.submit(body);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/api/v1/admin/agency-requests")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Demandes d'agence, les plus anciennes d'abord")
    public Page<AgencyRequestEntity> list(
            @RequestParam(required = false) AgencyRequestEntity.Status status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return requests.list(status, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 200)));
    }

    @GetMapping("/api/v1/admin/agency-requests/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Une demande, pour préremplir la création de l'agence")
    public AgencyRequestEntity get(@PathVariable Long id) {
        return requests.get(id);
    }

    @PostMapping("/api/v1/admin/agency-requests/{id}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    @Operation(summary = "Refuser une demande ; motif obligatoire, interne")
    @PlatformAction(value = "AGENCY_REQUEST_REJECTED", target = "#id", reason = "#body.reason()")
    public AgencyRequestEntity reject(@PathVariable Long id, @RequestBody ReasonRequest body) {
        return requests.reject(id, body.reason());
    }
}
