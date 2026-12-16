package com.example.backend.platform;

import com.example.backend.platform.PlatformOrganizationService.OrganizationRow;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/organizations")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Organisations (plateforme)", description = "Liste, suspension et réactivation")
public class PlatformOrganizationController {

    static final int MAX_SIZE = 200;

    public record ReasonRequest(String reason) {}

    private final PlatformOrganizationService organizations;

    public PlatformOrganizationController(PlatformOrganizationService organizations) {
        this.organizations = organizations;
    }

    @GetMapping
    @Operation(summary = "Agences et propriétaires, par nom")
    public Page<OrganizationRow> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Boolean suspended,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return organizations.list(
                q,
                type,
                suspended,
                PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_SIZE)));
    }

    @PostMapping("/{orgId}/suspend")
    @Operation(summary = "Ferme l'accès et masque ce qui est public ; motif obligatoire, interne")
    @PlatformAction(value = "ORG_SUSPENDED", org = "#orgId", reason = "#body.reason()")
    public OrganizationRow suspend(@PathVariable String orgId, @RequestBody ReasonRequest body) {
        return organizations.suspend(orgId, body.reason());
    }

    @PostMapping("/{orgId}/reactivate")
    @Operation(summary = "Rétablit l'accès et la visibilité ; motif obligatoire, interne")
    @PlatformAction(value = "ORG_REACTIVATED", org = "#orgId", reason = "#body.reason()")
    public OrganizationRow reactivate(@PathVariable String orgId, @RequestBody ReasonRequest body) {
        return organizations.reactivate(orgId, body.reason());
    }
}
