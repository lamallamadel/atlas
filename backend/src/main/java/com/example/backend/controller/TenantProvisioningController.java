package com.example.backend.controller;

import com.example.backend.entity.TenantProvisioningEntity;
import com.example.backend.platform.PlatformAction;
import com.example.backend.service.TenantProvisioningService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/provisioning")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Tenant Provisioning", description = "APIs for tenant provisioning and setup")
public class TenantProvisioningController {

    private final TenantProvisioningService provisioningService;

    public TenantProvisioningController(TenantProvisioningService provisioningService) {
        this.provisioningService = provisioningService;
    }

    @PostMapping("/initiate")
    @Operation(summary = "Initiate tenant provisioning")
    @PlatformAction(value = "AGENCY_PROVISIONING_STARTED", org = "#request['orgId']")
    public ResponseEntity<TenantProvisioningEntity> initiateProvisioning(
            @RequestBody Map<String, Object> request) {

        // Demande lue champ par champ : absent ou mal typé → 400, pas une erreur serveur (lot T4).
        String orgId = requiredText(request, "orgId");
        String companyName = requiredText(request, "companyName");
        String adminUserEmail = requiredText(request, "adminUserEmail");
        String adminUserName = optionalText(request, "adminUserName", "");
        String planTier = optionalText(request, "planTier", "starter").toLowerCase();
        if (!java.util.Set.of("starter", "professional", "enterprise").contains(planTier)) {
            throw new IllegalArgumentException("planTier : starter, professional ou enterprise");
        }
        Object sample = request.getOrDefault("includeSampleData", true);
        if (!(sample instanceof Boolean includeSampleData)) {
            throw new IllegalArgumentException("includeSampleData doit être true ou false");
        }
        TenantProvisioningEntity provisioning =
                provisioningService.initiateTenantProvisioning(
                        orgId,
                        companyName,
                        adminUserEmail,
                        adminUserName,
                        planTier,
                        includeSampleData);

        return ResponseEntity.status(HttpStatus.CREATED).body(provisioning);
    }

    @PostMapping("/{orgId}/provision")
    @Operation(summary = "Execute tenant provisioning")
    @PlatformAction(value = "AGENCY_PROVISIONED", org = "#orgId")
    public ResponseEntity<Map<String, String>> provisionTenant(@PathVariable String orgId) {
        provisioningService.provisionTenant(orgId);
        return ResponseEntity.ok(Map.of("message", "Provisioning started", "orgId", orgId));
    }

    @GetMapping("/{orgId}/status")
    @Operation(summary = "Get provisioning status")
    public ResponseEntity<TenantProvisioningEntity> getProvisioningStatus(
            @PathVariable String orgId) {
        Optional<TenantProvisioningEntity> provisioning =
                provisioningService.getProvisioningStatus(orgId);
        return provisioning.map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    private static String requiredText(Map<String, Object> request, String key) {
        Object value = request.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(key + " est obligatoire");
        }
        return text.trim();
    }

    private static String optionalText(Map<String, Object> request, String key, String fallback) {
        Object value = request.get(key);
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException(key + " doit être un texte");
        }
        return text;
    }
}
