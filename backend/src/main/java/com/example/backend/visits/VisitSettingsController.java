package com.example.backend.visits;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.util.TenantContext;
import com.example.backend.visits.VisitSettingsService.VisitSettings;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Jours et heures de visite ouverts à la réservation en ligne (écran « Équipe »). */
@RestController
@RequestMapping("/api/v1/visits/settings")
@RequiresFeature(Feature.MODULE_VISIT_BOOKING)
public class VisitSettingsController {

    private final VisitSettingsService settings;

    public VisitSettingsController(VisitSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    public VisitSettings get() {
        return settings.get(TenantContext.getOrgId());
    }

    @PutMapping
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public VisitSettings update(@RequestBody VisitSettings body) {
        return settings.update(TenantContext.getOrgId(), body);
    }
}
