package com.example.backend.agents;

import com.example.backend.ai.AiFunction;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entitlement.*;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.util.TenantContext;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/annonces/{id}/portal-text")
@RequiresFeature(Feature.MODULE_AGENT_SYNDICATION)
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
public class ListingCopyController {
    public record Request(String portal, String language) {}

    public record Proposal(String title, String description) {}

    private final AgentsService agents;
    private final AnnonceRepository listings;
    private final BrainClientService brain;

    public ListingCopyController(
            AgentsService agents, AnnonceRepository listings, BrainClientService brain) {
        this.agents = agents;
        this.listings = listings;
        this.brain = brain;
    }

    @PostMapping
    public Proposal suggest(@PathVariable Long id, @RequestBody Request req) {
        if (req.portal() == null
                || req.language() == null
                || !Set.of("MUBAWAB", "AVITO").contains(req.portal())
                || !Set.of("fr", "ar").contains(req.language()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LISTING_COPY_INPUT");
        if (com.example.backend.util.CurrentUser.hasAnyRole("SUPER_ADMIN"))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SUPPORT_READ_ONLY");
        String org = TenantContext.getOrgId();
        var a =
                listings.findById(id)
                        .filter(l -> org.equals(l.getOrgId()))
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!agents.aiAllowed(org, AgentKey.SYNDICATION))
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AI_UNAVAILABLE: vérifiez l’activation, l’annexe et le quota.");
        var text =
                brain.agentText(
                                AiFunction.SYNDICATION,
                                ListingCopy.body(a, req.portal(), req.language()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.SERVICE_UNAVAILABLE, "LLM_UNAVAILABLE"));
        var checked = ListingCopy.check(text, a, req.language());
        if (checked.rejection() != null)
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    checked.rejection() == ListingCopy.Rejection.NUMBER
                            ? "COPY_NUMBERS: le texte proposé cite un chiffre absent de l’annonce."
                            : "COPY_REFUSED");
        return checked.proposal();
    }
}
