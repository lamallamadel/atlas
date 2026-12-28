package com.example.backend.controller;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entity.*;
import com.example.backend.platform.PlatformAction;
import com.example.backend.platform.PlatformAgencyService;
import com.example.backend.service.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/white-label")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(
        name = "White-Label Admin",
        description = "Super-admin APIs for managing tenant branding and configuration")
public class WhiteLabelAdminController {

    private final WhiteLabelService whiteLabelService;
    private final DynamicThemeService themeService;
    private final EntitlementService entitlementService;
    private final PlatformAgencyService agencies;

    public WhiteLabelAdminController(
            WhiteLabelService whiteLabelService,
            DynamicThemeService themeService,
            EntitlementService entitlementService,
            PlatformAgencyService agencies) {
        this.whiteLabelService = whiteLabelService;
        this.themeService = themeService;
        this.entitlementService = entitlementService;
        this.agencies = agencies;
    }

    @GetMapping("/{orgId}")
    @Operation(summary = "Get white-label configuration for tenant")
    public ResponseEntity<WhiteLabelConfigEntity> getConfig(@PathVariable String orgId) {
        WhiteLabelConfigEntity config = whiteLabelService.getConfig(orgId);
        return ResponseEntity.ok(config);
    }

    @PutMapping("/{orgId}")
    @Operation(summary = "Update white-label configuration")
    @PlatformAction(value = "WHITE_LABEL_UPDATED", org = "#orgId")
    public ResponseEntity<WhiteLabelConfigEntity> updateConfig(
            @PathVariable String orgId, @Valid @RequestBody WhiteLabelConfigEntity config) {
        agencies.agency(orgId);
        WhiteLabelConfigEntity updated = whiteLabelService.createOrUpdate(orgId, config);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/{orgId}/theme")
    @Operation(summary = "Get tenant theme CSS properties")
    public ResponseEntity<Map<String, String>> getTheme(@PathVariable String orgId) {
        Map<String, String> theme = themeService.getTenantTheme(orgId);
        return ResponseEntity.ok(theme);
    }

    @GetMapping("/{orgId}/theme/css")
    @Operation(summary = "Get tenant theme as CSS")
    public ResponseEntity<String> getThemeCss(@PathVariable String orgId) {
        Map<String, String> theme = themeService.getTenantTheme(orgId);
        String css = themeService.generateCssProperties(theme);
        return ResponseEntity.ok().header("Content-Type", "text/css").body(css);
    }

    @GetMapping("/{orgId}/features")
    @Operation(summary = "Get all feature flags for tenant")
    public ResponseEntity<List<FeatureFlagEntity>> getFeatures(@PathVariable String orgId) {
        // Modules du catalogue inclus, même sans ligne (actifs par défaut).
        return ResponseEntity.ok(entitlementService.adminView(orgId));
    }

    @PutMapping("/{orgId}/features/{featureKey}")
    @Operation(summary = "Toggle feature flag")
    @PlatformAction(
            value = "FEATURE_TOGGLED",
            org = "#orgId",
            target = "#featureKey + ':' + #enabled")
    public ResponseEntity<FeatureFlagEntity> toggleFeature(
            @PathVariable String orgId,
            @PathVariable String featureKey,
            @RequestParam boolean enabled) {

        agencies.agency(orgId);
        // Crée la ligne au besoin pour un module du catalogue ; le socle core.* est refusé.
        FeatureFlagEntity updated = entitlementService.setEnabled(orgId, featureKey, enabled);
        return ResponseEntity.ok(updated);
    }

    @PutMapping("/{orgId}/ssl")
    @Operation(summary = "Update SSL certificate status")
    @PlatformAction(value = "WHITE_LABEL_SSL", org = "#orgId")
    public ResponseEntity<Void> updateSslStatus(
            @PathVariable String orgId, @RequestBody Map<String, Object> sslInfo) {
        agencies.agency(orgId);
        // État posé par la plateforme une fois le certificat réellement émis (lot T4) : valeurs
        // connues seulement, dates gardées (elles étaient effacées à chaque appel).
        Object status = sslInfo.get("status");
        if (!(status instanceof String text)
                || !java.util.Set.of("pending", "active", "expired", "failed").contains(text)) {
            throw new IllegalArgumentException("status : pending, active, expired ou failed");
        }
        whiteLabelService.updateSslCertificate(
                orgId, text, dateOf(sslInfo, "issuedAt"), dateOf(sslInfo, "expiresAt"));
        return ResponseEntity.ok().build();
    }

    private static java.time.LocalDateTime dateOf(Map<String, Object> body, String key) {
        Object value = body.get(key);
        if (value == null) {
            return null;
        }
        try {
            String text = String.valueOf(value);
            return text.length() == 10
                    ? java.time.LocalDate.parse(text).atStartOfDay()
                    : java.time.LocalDateTime.parse(text);
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException(key + " : date ISO attendue");
        }
    }
}
