package com.example.backend.publicapi;

import com.example.backend.dto.DossierResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.oauthapps.OAuthCaller;
import com.example.backend.oauthapps.OAuthScope;
import com.example.backend.oauthapps.RequiresOAuthScope;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API publique de l'agence (SF-20) : création de leads, notes, recherche de dossier (lot 3.2),
 * annonces publiées et rendez-vous (lot 3.3). L'agence et la signature viennent de la clé ; créer
 * demande la portée {@code WRITE}.
 */
@RestController
@RequestMapping("/api/public/v1")
@Tag(name = "Public API v1", description = "Public API endpoints for third-party integrations")
@SecurityRequirement(name = "apiKey")
public class PublicApiLeadController {

    private final PublicApiLeadService leads;
    private final PublicApiReadService reads;
    private final PublicApiWebhookService webhooks;
    private final EntitlementService entitlements;

    public PublicApiLeadController(
            PublicApiLeadService leads,
            PublicApiReadService reads,
            PublicApiWebhookService webhooks,
            EntitlementService entitlements) {
        this.leads = leads;
        this.reads = reads;
        this.webhooks = webhooks;
        this.entitlements = entitlements;
    }

    @PostMapping("/webhooks")
    @RequiresOAuthScope(OAuthScope.WEBHOOKS_MANAGE)
    @Operation(
            summary = "Subscribe to an event",
            description =
                    "Abonne une adresse à un événement de l'agence ; le secret de signature"
                            + " (X-Webhook-Signature, HMAC-SHA256) n'est donné qu'ici")
    public ResponseEntity<Map<String, Object>> subscribe(
            @RequestAttribute("orgId") String orgId,
            @RequestAttribute(value = "apiKeyName", required = false) String keyName,
            @RequestAttribute(value = OAuthCaller.GRANT_ATTRIBUTE, required = false) Long grantId,
            @RequestAttribute(value = OAuthCaller.SCOPES_ATTRIBUTE, required = false)
                    java.util.Set<OAuthScope> scopes,
            @RequestBody PublicApiWebhookService.SubscribeRequest request) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        webhooks.subscribe(
                                orgId,
                                keyName == null ? "API" : keyName,
                                grantId,
                                scopes,
                                request));
    }

    @GetMapping("/webhooks")
    @RequiresOAuthScope(OAuthScope.WEBHOOKS_MANAGE)
    @Operation(summary = "List subscriptions made by the API")
    public List<Map<String, Object>> subscriptions(@RequestAttribute("orgId") String orgId) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return webhooks.list(orgId);
    }

    @DeleteMapping("/webhooks/{id}")
    @RequiresOAuthScope(OAuthScope.WEBHOOKS_MANAGE)
    @Operation(summary = "Unsubscribe", description = "Seulement un abonnement créé par l'API")
    public ResponseEntity<Void> unsubscribe(
            @RequestAttribute("orgId") String orgId, @PathVariable Long id) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        webhooks.unsubscribe(orgId, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/annonces")
    @RequiresOAuthScope(OAuthScope.ANNONCES_READ)
    @Operation(
            summary = "List published listings",
            description =
                    "Annonces publiées de l'agence, du plus ancien changement au plus récent ;"
                            + " updatedSince en ISO 8601, size 100 au plus")
    public PublicApiReadService.PageView<PublicApiReadService.ListingView> listings(
            @RequestAttribute("orgId") String orgId,
            @RequestParam(required = false) String updatedSince,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return reads.listings(orgId, updatedSince, page, size);
    }

    @GetMapping("/appointments")
    @RequiresOAuthScope(OAuthScope.APPOINTMENTS_READ)
    @Operation(
            summary = "List appointments",
            description =
                    "Rendez-vous de l'agence, du plus ancien changement au plus récent ;"
                            + " filtres updatedSince et status")
    public PublicApiReadService.PageView<PublicApiReadService.AppointmentView> appointments(
            @RequestAttribute("orgId") String orgId,
            @RequestParam(required = false) String updatedSince,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return reads.appointments(orgId, updatedSince, status, page, size);
    }

    @PostMapping("/leads")
    @RequiresApiScope(ApiScope.WRITE)
    @RequiresOAuthScope(OAuthScope.DOSSIERS_WRITE)
    @Operation(
            summary = "Create a lead",
            description =
                    "201 nouveau dossier ; 200 ajouté au dossier ouvert du même téléphone ou"
                            + " e-mail ; 409 clé d'idempotence déjà utilisée pour un autre lead")
    public ResponseEntity<Map<String, Object>> createLead(
            @RequestAttribute("orgId") String orgId,
            @RequestAttribute(value = "apiKeyId", required = false) Long keyId,
            @RequestAttribute("apiKeyName") String keyName,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody PublicApiLeadService.LeadRequest request) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        PublicApiLeadService.Answer answer =
                leads.createLead(orgId, keyId, keyName, request, idempotencyKey);
        return ResponseEntity.status(answer.status()).body(answer.body());
    }

    @PostMapping("/dossiers/{id}/notes")
    @RequiresApiScope(ApiScope.WRITE)
    @RequiresOAuthScope(OAuthScope.DOSSIERS_WRITE)
    @Operation(summary = "Add a note", description = "Note signée du nom de la clé")
    public ResponseEntity<Map<String, Object>> addNote(
            @RequestAttribute("orgId") String orgId,
            @RequestAttribute("apiKeyName") String keyName,
            @PathVariable Long id,
            @RequestBody PublicApiLeadService.NoteRequest request) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(leads.addNote(orgId, keyName, id, request == null ? null : request.text()));
    }

    @GetMapping("/dossiers/search")
    @RequiresOAuthScope(OAuthScope.DOSSIERS_READ)
    @Operation(
            summary = "Find dossiers by phone or e-mail",
            description = "Dossiers ouverts de l'agence, 20 au plus, les plus récents d'abord")
    public List<DossierResponse> search(
            @RequestAttribute("orgId") String orgId,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String email) {
        entitlements.require(orgId, Feature.ADDON_PUBLIC_API);
        return leads.search(orgId, phone, email);
    }
}
