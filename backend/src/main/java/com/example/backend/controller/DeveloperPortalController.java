package com.example.backend.controller;

import com.example.backend.dto.*;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.service.ApiKeyService;
import com.example.backend.service.ApiUsageTrackingService;
import com.example.backend.service.WebhookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/developer")
@Tag(name = "Developer Portal", description = "API key and webhook management for developers")
// Clés d'API et webhooks de l'agence : l'administrateur (avant : tout membre, y compris un
// agent, pouvait créer une clé d'accès à toutes les données de l'agence).
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class DeveloperPortalController {

    private final ApiKeyService apiKeyService;
    private final WebhookService webhookService;
    private final ApiUsageTrackingService usageTrackingService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.ApiUsageStatsService usageStats;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.publicapi.ApiKeyLimits keyLimits;

    /** Portée et limite d'une clé (SF-20, EX-API-014 et 015). */
    public record UpdateApiKeyRequest(String scopes, Integer requestsPerMinute) {}

    /** Plafond de limite par minute des clés de l'agence : 60, 600 pour le palier Réseau. */
    public record KeyLimits(int ceiling) {}

    public DeveloperPortalController(
            ApiKeyService apiKeyService,
            WebhookService webhookService,
            ApiUsageTrackingService usageTrackingService) {
        this.apiKeyService = apiKeyService;
        this.webhookService = webhookService;
        this.usageTrackingService = usageTrackingService;
    }

    @PostMapping("/api-keys")
    @Operation(summary = "Create API key", description = "Generate a new API key")
    public ResponseEntity<ApiKeyResponse> createApiKey(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @Valid @RequestBody CreateApiKeyRequest request) {
        String orgId = currentOrg();
        ApiKeyService.ApiKeyCreateResult result =
                apiKeyService.createApiKey(
                        orgId,
                        request.getName(),
                        request.getDescription(),
                        // Le niveau (quota d'appels) suit l'offre : seule la plateforme le relève.
                        com.example.backend.util.CurrentUser.hasAnyRole("SUPER_ADMIN")
                                ? request.getTier()
                                : com.example.backend.entity.ApiKeyEntity.ApiTier.FREE,
                        scopesOf(request.getScopes()),
                        request.getExpiresAt(),
                        limitOf(orgId, request.getRequestsPerMinute()));

        ApiKeyResponse response = ApiKeyResponse.from(result.getEntity());
        response.setPlainTextKey(result.getPlainTextKey());

        return ResponseEntity.ok(response);
    }

    @GetMapping("/api-keys")
    @Operation(summary = "List API keys", description = "Get all API keys for the organization")
    public ResponseEntity<List<ApiKeyResponse>> listApiKeys(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId) {
        String orgId = currentOrg();
        List<ApiKeyResponse> keys =
                apiKeyService.getApiKeysByOrg(orgId).stream()
                        .map(ApiKeyResponse::from)
                        .collect(Collectors.toList());
        return ResponseEntity.ok(keys);
    }

    @GetMapping("/api-keys/{id}")
    @Operation(summary = "Get API key", description = "Get details of a specific API key")
    public ResponseEntity<ApiKeyResponse> getApiKey(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id) {
        String orgId = currentOrg();
        return apiKeyService
                .getApiKey(id, orgId)
                .map(ApiKeyResponse::from)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/api-keys/{id}")
    @Operation(summary = "Update API key", description = "Change an API key's scope and limit")
    public ResponseEntity<ApiKeyResponse> updateApiKey(
            @PathVariable Long id, @RequestBody UpdateApiKeyRequest request) {
        String orgId = currentOrg();
        return apiKeyService
                .updateApiKey(
                        id,
                        orgId,
                        scopesOf(request.scopes()),
                        limitOf(orgId, request.requestsPerMinute()))
                .map(ApiKeyResponse::from)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/api-keys/limits")
    @Operation(summary = "API key limits", description = "Highest per-minute limit of a key")
    public KeyLimits keyLimits() {
        return new KeyLimits(keyLimits.ceiling(currentOrg()));
    }

    private static String scopesOf(String requested) {
        try {
            return com.example.backend.publicapi.ApiScope.format(
                    com.example.backend.publicapi.ApiScope.parse(requested));
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private Integer limitOf(String orgId, Integer requested) {
        try {
            return keyLimits.choose(orgId, requested);
        } catch (IllegalArgumentException e) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/api-keys/{id}")
    @Operation(summary = "Revoke API key", description = "Revoke an API key")
    public ResponseEntity<Void> revokeApiKey(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id) {
        String orgId = currentOrg();
        apiKeyService.revokeApiKey(id, orgId);
        return ResponseEntity.noContent().build();
    }

    /** Utilisation de l'API par l'agence : totaux, par jour, par route et par clé. */
    @GetMapping("/usage")
    @Operation(summary = "API usage statistics of the agency")
    public com.example.backend.service.ApiUsageStatsService.Stats usageStats(
            @RequestParam(defaultValue = "30") int days) {
        return usageStats.forOrg(currentOrg(), days);
    }

    @GetMapping("/api-keys/{id}/usage")
    @Operation(summary = "Get API key usage", description = "Get usage statistics for an API key")
    public ResponseEntity<List<Map<String, Object>>> getApiKeyUsage(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id,
            @RequestParam(required = false, defaultValue = "30") int days) {
        String orgId = currentOrg();
        // api_usage n'a pas de filtre d'agence : la clé doit être celle de l'agence (lot T4).
        if (apiKeyService.getApiKey(id, orgId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(days);

        List<Map<String, Object>> usage =
                usageTrackingService.getUsageByApiKey(id, startDate, endDate).stream()
                        .map(
                                u ->
                                        Map.<String, Object>of(
                                                "date", u.getUsageDate(),
                                                "endpoint", u.getEndpoint(),
                                                "requestCount", u.getRequestCount(),
                                                "successCount", u.getSuccessCount(),
                                                "errorCount", u.getErrorCount(),
                                                "avgResponseTimeMs", u.getAvgResponseTimeMs()))
                        .collect(Collectors.toList());

        return ResponseEntity.ok(usage);
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @PostMapping("/webhooks")
    @Operation(summary = "Create webhook subscription", description = "Subscribe to webhook events")
    public ResponseEntity<WebhookSubscriptionResponse> createWebhookSubscription(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @Valid @RequestBody CreateWebhookSubscriptionRequest request) {
        String orgId = currentOrg();
        WebhookSubscriptionEntity subscription =
                webhookService.createSubscription(
                        orgId,
                        request.getName(),
                        request.getUrl(),
                        request.getEventType(),
                        request.getDescription(),
                        request.getRetryPolicy());

        return ResponseEntity.ok(WebhookSubscriptionResponse.from(subscription, true));
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @GetMapping("/webhooks")
    @Operation(
            summary = "List webhook subscriptions",
            description = "Get all webhook subscriptions")
    public ResponseEntity<List<WebhookSubscriptionResponse>> listWebhookSubscriptions(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId) {
        String orgId = currentOrg();
        List<WebhookSubscriptionResponse> subscriptions =
                webhookService.getSubscriptionsByOrg(orgId).stream()
                        .map(s -> WebhookSubscriptionResponse.from(s, false))
                        .collect(Collectors.toList());
        return ResponseEntity.ok(subscriptions);
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @GetMapping("/webhooks/{id}")
    @Operation(
            summary = "Get webhook subscription",
            description = "Get details of a webhook subscription")
    public ResponseEntity<WebhookSubscriptionResponse> getWebhookSubscription(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id) {
        String orgId = currentOrg();
        return webhookService
                .getSubscription(id, orgId)
                .map(s -> WebhookSubscriptionResponse.from(s, true))
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @PatchMapping("/webhooks/{id}/status")
    @Operation(
            summary = "Update webhook status",
            description = "Enable or disable a webhook subscription")
    public ResponseEntity<Void> updateWebhookStatus(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String orgId = currentOrg();
        WebhookSubscriptionEntity.WebhookStatus status;
        try {
            status =
                    WebhookSubscriptionEntity.WebhookStatus.valueOf(
                            String.valueOf(body.get("status")));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("status : ACTIVE, PAUSED ou DISABLED");
        }
        webhookService.updateSubscriptionStatus(id, orgId, status);
        return ResponseEntity.noContent().build();
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @DeleteMapping("/webhooks/{id}")
    @Operation(
            summary = "Delete webhook subscription",
            description = "Remove a webhook subscription")
    public ResponseEntity<Void> deleteWebhookSubscription(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id) {
        String orgId = currentOrg();
        webhookService.deleteSubscription(id, orgId);
        return ResponseEntity.noContent().build();
    }

    @RequiresFeature(Feature.ADDON_PUBLIC_API)
    @GetMapping("/webhooks/{id}/deliveries")
    @Operation(
            summary = "Get webhook deliveries",
            description = "Get delivery history for a webhook")
    public ResponseEntity<Page<Map<String, Object>>> getWebhookDeliveries(
            @RequestAttribute(value = "orgId", required = false) String apiKeyOrgId,
            @PathVariable Long id,
            Pageable pageable) {
        String orgId = currentOrg();
        Page<Map<String, Object>> deliveries =
                webhookService
                        .getDeliveries(id, orgId, pageable)
                        .map(
                                d -> {
                                    Map<String, Object> line = new java.util.LinkedHashMap<>();
                                    line.put("id", d.getId());
                                    line.put("eventType", d.getEventType());
                                    line.put("status", d.getStatus());
                                    line.put("attemptCount", d.getAttemptCount());
                                    // Vide tant que l'envoi attend son tour.
                                    line.put("lastAttemptAt", d.getLastAttemptAt());
                                    line.put(
                                            "responseStatusCode",
                                            d.getResponseStatusCode() != null
                                                    ? d.getResponseStatusCode()
                                                    : 0);
                                    line.put(
                                            "errorMessage",
                                            d.getErrorMessage() != null
                                                    ? d.getErrorMessage()
                                                    : "");
                                    return line;
                                });
        return ResponseEntity.ok(deliveries);
    }

    /** Agence de la requête (jeton et en-tête X-Org-Id vérifiés par le filtre d'agence). */
    private static String currentOrg() {
        return com.example.backend.util.TenantContext.getOrgId();
    }
}
