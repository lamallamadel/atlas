package com.example.backend.deals;

import com.example.backend.deals.EntrustedPropertyService.EntrustmentView;
import com.example.backend.deals.EntrustedPropertyService.OwnerRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Bien confié à l'agence hors d'Atlas et ses propriétaires, depuis l'annonce (ADR 0015). */
@RestController
@RequestMapping("/api/v1/annonces/{annonceId}/entrustment")
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
public class EntrustedPropertyController {

    public record EntrustRequest(@NotNull OpportunityEntity.Origin origin) {}

    private final EntrustedPropertyService service;

    public EntrustedPropertyController(EntrustedPropertyService service) {
        this.service = service;
    }

    @GetMapping
    public EntrustmentView view(@PathVariable Long annonceId) {
        return service.view(annonceId);
    }

    @PutMapping
    public EntrustmentView entrust(
            @PathVariable Long annonceId, @Valid @RequestBody EntrustRequest request) {
        return service.entrust(annonceId, request.origin());
    }

    @PostMapping("/owners")
    public EntrustmentView addOwner(
            @PathVariable Long annonceId, @Valid @RequestBody OwnerRequest request) {
        return service.addOwner(annonceId, request);
    }

    @DeleteMapping("/owners/{ownerId}")
    public EntrustmentView removeOwner(@PathVariable Long annonceId, @PathVariable Long ownerId) {
        return service.removeOwner(annonceId, ownerId);
    }
}
