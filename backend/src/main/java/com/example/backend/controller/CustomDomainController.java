package com.example.backend.controller;

import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.service.CustomDomainService;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/custom-domains")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Custom Domains", description = "Custom domain and SSL certificate management")
public class CustomDomainController {

    private final CustomDomainService domainService;

    public CustomDomainController(CustomDomainService domainService) {
        this.domainService = domainService;
    }

    @GetMapping
    @Operation(summary = "Get all custom domains for current tenant")
    public ResponseEntity<List<CustomDomainMappingEntity>> getDomains() {
        String orgId = TenantContext.getOrgId();
        List<CustomDomainMappingEntity> domains = domainService.getOrgDomains(orgId);
        return ResponseEntity.ok(domains);
    }

    @GetMapping("/availability")
    @Operation(summary = "Domaine propre ouvert sur Atlas ? Cible du CNAME, certificats (SF-13)")
    public CustomDomainService.Availability availability() {
        return domainService.availability();
    }

    @PostMapping
    @Operation(summary = "Add custom domain")
    public ResponseEntity<CustomDomainMappingEntity> addDomain(
            @RequestBody Map<String, Object> request) {
        String orgId = TenantContext.getOrgId();
        Object rawDomain = request.get("domain");
        Object rawPrimary = request.getOrDefault("isPrimary", false);
        if (!(rawDomain instanceof String domain) || !(rawPrimary instanceof Boolean isPrimary)) {
            throw new IllegalArgumentException("domain (texte) et isPrimary (true/false)");
        }

        CustomDomainMappingEntity mapping = domainService.addCustomDomain(orgId, domain, isPrimary);
        return ResponseEntity.ok(mapping);
    }

    @PostMapping("/{domain}/verify")
    @Operation(summary = "Verify DNS configuration and provision SSL")
    public ResponseEntity<Map<String, Object>> verifyDomain(@PathVariable String domain) {
        boolean verified = domainService.verifyDnsConfiguration(TenantContext.getOrgId(), domain);

        return ResponseEntity.ok(
                Map.of(
                        "domain", domain,
                        "verified", verified,
                        "message",
                                verified
                                        ? "DNS vérifié : certificat en attente de la plateforme"
                                        : "DNS verification pending"));
    }

    @DeleteMapping("/{domain}")
    @Operation(summary = "Remove custom domain")
    public ResponseEntity<Void> removeDomain(@PathVariable String domain) {
        domainService.removeDomain(TenantContext.getOrgId(), domain);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{domain}")
    @Operation(summary = "Get domain mapping details")
    public ResponseEntity<CustomDomainMappingEntity> getDomain(@PathVariable String domain) {
        return domainService
                .getDomainMapping(TenantContext.getOrgId(), domain)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
