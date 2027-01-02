package com.example.backend.followup;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Plans de suivi (SF-33, lot 5.1) : lecture et refus. « Mes dossiers » s'applique : un agent limité
 * à ses dossiers ne lit ni n'écarte le plan d'un collègue (404).
 */
@RestController
@RequiresFeature(Feature.MODULE_AGENT_FOLLOW_UP)
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
public class FollowUpPlanController {

    private final FollowUpPlans plans;

    public FollowUpPlanController(FollowUpPlans plans) {
        this.plans = plans;
    }

    @GetMapping("/api/v1/follow-up-plans")
    public FollowUpPlans.Inbox list(
            @RequestParam(required = false) String status,
            @RequestParam(name = "mine", defaultValue = "false") boolean mine) {
        return plans.list(status, mine);
    }

    @GetMapping("/api/v1/dossiers/{id}/follow-up-plan")
    public FollowUpPlans.Overview ofDossier(@PathVariable Long id) {
        return plans.of(id);
    }

    @PostMapping("/api/v1/follow-up-plans/{id}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@PathVariable Long id) {
        plans.dismiss(id);
    }
}
