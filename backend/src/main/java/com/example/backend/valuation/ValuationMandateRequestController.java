package com.example.backend.valuation;

import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Estimation du bien d'une demande de mandat d'un particulier (SF-33 § 8, lot 4.3, EX-AGT-091).
 * Deux modules sont exigés : l'estimation du bien et la bourse aux mandats ; l'un fermé, 403 {@code
 * FEATURE_DISABLED}. Ouverte aux membres de terrain de l'agence ; ni le comptable ({@code
 * AccountantScope}) ni le particulier n'y ont accès. Le droit de lire la demande est relu par la
 * bourse aux mandats à chaque appel.
 */
@RestController
@RequestMapping("/api/v1/marketplace/requests/{id}/valuations")
@RequiresFeature(Feature.MODULE_AGENT_VALUATION)
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
public class ValuationMandateRequestController {

    private final ValuationService service;
    private final EntitlementService entitlements;

    public ValuationMandateRequestController(
            ValuationService service, EntitlementService entitlements) {
        this.service = service;
        this.entitlements = entitlements;
    }

    /** Bloc « Estimation » de la demande : ce que la demande donne et la dernière estimation. */
    @GetMapping
    public ValuationService.Page page(@PathVariable Long id) {
        entitlements.require(Feature.MODULE_MANDATE_MARKETPLACE);
        return service.requestPage(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ValuationService.View estimate(
            @PathVariable Long id, @RequestBody(required = false) ValuationService.Request body) {
        entitlements.require(Feature.MODULE_MANDATE_MARKETPLACE);
        return service.estimateRequest(id, body);
    }
}
