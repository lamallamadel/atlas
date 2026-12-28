package com.example.backend.ai;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dossiers/{dossierId}/ai-proposals")
@RequiresFeature(Feature.MODULE_ASSISTANT)
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
public class AiProposalController {

    private final AiProposals proposals;

    public AiProposalController(AiProposals proposals) {
        this.proposals = proposals;
    }

    @GetMapping
    public AiProposals.Overview list(@PathVariable Long dossierId) {
        return proposals.of(dossierId);
    }

    @PostMapping("/{id}/accept")
    public AiProposals.View accept(@PathVariable Long dossierId, @PathVariable Long id) {
        return proposals.decide(dossierId, id, true);
    }

    @PostMapping("/{id}/dismiss")
    public AiProposals.View dismiss(@PathVariable Long dossierId, @PathVariable Long id) {
        return proposals.decide(dossierId, id, false);
    }
}
