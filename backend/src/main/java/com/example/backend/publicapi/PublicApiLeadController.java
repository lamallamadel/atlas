package com.example.backend.publicapi;

import com.example.backend.dto.DossierResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
 * Création de leads, notes et recherche de dossier par l'API publique (SF-20, lot 3.2). L'agence
 * et la signature viennent de la clé ; créer demande la portée {@code WRITE}.
 */
@RestController
@RequestMapping("/api/public/v1")
@Tag(name = "Public API v1", description = "Public API endpoints for third-party integrations")
@SecurityRequirement(name = "apiKey")
public class PublicApiLeadController {

    private final PublicApiLeadService leads;
    private final EntitlementService entitlements;

    public PublicApiLeadController(PublicApiLeadService leads, EntitlementService entitlements) {
        this.leads = leads;
        this.entitlements = entitlements;
    }

    @PostMapping("/leads")
    @RequiresApiScope(ApiScope.WRITE)
    @Operation(
            summary = "Create a lead",
            description =
                    "201 nouveau dossier ; 200 ajouté au dossier ouvert du même téléphone ou"
                            + " e-mail ; 409 clé d'idempotence déjà utilisée pour un autre lead")
    public ResponseEntity<Map<String, Object>> createLead(
            @RequestAttribute("orgId") String orgId,
            @RequestAttribute("apiKeyId") Long keyId,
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
