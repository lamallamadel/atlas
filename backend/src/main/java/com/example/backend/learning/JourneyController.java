package com.example.backend.learning;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.learning.JourneyService.Journey;
import com.example.backend.util.TenantContext;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Parcours des dossiers de l'agence, par cohorte d'arrivée (page « Parcours »). */
@RestController
@RequiresFeature(Feature.MODULE_JOURNEY)
public class JourneyController {

    private final JourneyService journeys;

    public JourneyController(JourneyService journeys) {
        this.journeys = journeys;
    }

    @GetMapping("/api/v1/learning/journey")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public Journey journey(
            @RequestParam(defaultValue = "3") int months,
            @RequestParam(required = false) String source) {
        return journeys.forOrg(TenantContext.getOrgId(), months, source);
    }
}
