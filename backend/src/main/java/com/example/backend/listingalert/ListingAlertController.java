package com.example.backend.listingalert;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Alertes de diffusion (SF-33 § 8, lot 3). Ouvertes aux membres de terrain de l'agence ; le
 * comptable n'y a pas accès ({@code AccountantScope}). Module fermé : 403 {@code FEATURE_DISABLED}.
 */
@RestController
@RequestMapping("/api/v1/listing-alerts")
@RequiresFeature(Feature.MODULE_AGENT_SYNDICATION)
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
public class ListingAlertController {

    private final ListingAlertService service;

    public ListingAlertController(ListingAlertService service) {
        this.service = service;
    }

    /** {@code status} : OPEN (défaut), FIXED, IGNORED ou ALL. */
    @GetMapping
    public ListingAlertService.View list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long annonceId) {
        return service.list(status, annonceId);
    }

    @PostMapping("/{id}/ignore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ignore(
            @PathVariable Long id,
            @RequestBody(required = false) ListingAlertService.IgnoreRequest body) {
        service.ignore(id, body);
    }
}
