package com.example.backend.agents;

import com.example.backend.ai.AiFunction;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entitlement.*;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.util.TenantContext;
import com.example.backend.valuation.ValuationPitch;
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
        Map<String, String> facts = new LinkedHashMap<>();
        if (a.getCategory() != null
                && Set.of(
                                "appartement",
                                "villa",
                                "maison",
                                "terrain",
                                "bureau",
                                "local commercial",
                                "riad",
                                "studio",
                                "duplex",
                                "immeuble",
                                "ferme",
                                "entrepôt")
                        .contains(a.getCategory().toLowerCase(Locale.ROOT)))
            facts.put("category", a.getCategory().toLowerCase(Locale.ROOT));
        if (a.getType() != null) facts.put("transaction", a.getType().name());
        if (a.getRooms() != null) facts.put("rooms", a.getRooms().toString());
        if (a.getBedrooms() != null) facts.put("bedrooms", a.getBedrooms().toString());
        if (a.getSurface() != null) facts.put("surface", a.getSurface().toString());
        if (a.getPrice() != null) facts.put("price", a.getPrice().toPlainString());
        var text =
                brain.agentText(
                                AiFunction.SYNDICATION,
                                Map.of(
                                        "task",
                                        "listing",
                                        "portal",
                                        req.portal(),
                                        "language",
                                        req.language(),
                                        "facts",
                                        facts))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.SERVICE_UNAVAILABLE, "LLM_UNAVAILABLE"));
        String[] pair = text.split("\\R", 2);
        if (pair.length != 2
                || pair[0].isBlank()
                || pair[0].length() > 120
                || pair[1].isBlank()
                || text.matches("(?is).*(https?:|www[.]|@|[<>]|[+]212).*"))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "COPY_REFUSED");
        // Un prix ou une surface inventés partiraient sur tous les canaux de l'annonce.
        List<Double> known = new ArrayList<>();
        for (Number n : new Number[] {a.getRooms(), a.getBedrooms(), a.getSurface(), a.getPrice()})
            if (n != null) known.add(n.doubleValue());
        if (ValuationPitch.inventsNumber(pair[0], known)
                || ValuationPitch.inventsNumber(pair[1], known))
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "COPY_NUMBERS: le texte proposé cite un chiffre absent de l’annonce.");
        return new Proposal(pair[0].strip(), pair[1].strip());
    }
}
