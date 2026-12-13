package com.example.backend.controller;

import com.example.backend.mandate.AgencyDirectoryService;
import com.example.backend.mandate.MandateLifecycleService;
import com.example.backend.mandate.MandateMarketplaceService;
import com.example.backend.mandate.MarketplaceViews;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Cas d'usage n°1, lot B, côté propriétaire : annuaire des agences, demandes d'accompagnement,
 * comparaison des propositions, échanges, acceptation par code, mandats.
 */
@RestController
@RequestMapping("/api/v1/owner")
@PreAuthorize("hasRole('OWNER')")
@Tag(name = "Owner mandates", description = "Bourse aux mandats, côté propriétaire")
public class OwnerMandateController {

    private final AgencyDirectoryService directory;
    private final MandateMarketplaceService marketplace;
    private final MandateLifecycleService lifecycle;
    private final com.example.backend.mandate.VerificationService verification;
    private final com.example.backend.mandate.MandateOfferService offers;
    private final com.example.backend.mandate.AgencyPerformanceService performance;
    private final com.example.backend.mandate.MandateSignatureService signatures;

    public OwnerMandateController(
            AgencyDirectoryService directory,
            MandateMarketplaceService marketplace,
            MandateLifecycleService lifecycle,
            com.example.backend.mandate.VerificationService verification,
            com.example.backend.mandate.MandateOfferService offers,
            com.example.backend.mandate.AgencyPerformanceService performance,
            com.example.backend.mandate.MandateSignatureService signatures) {
        this.signatures = signatures;
        this.performance = performance;
        this.verification = verification;
        this.offers = offers;
        this.directory = directory;
        this.marketplace = marketplace;
        this.lifecycle = lifecycle;
    }

    public record MessageBody(String body) {}

    public record CodeBody(String code) {}

    /**
     * Indices de performance publiés des agences demandées (au plus 20), réduits aux indicateurs
     * mesurés au moins 3 fois. Une agence qui n'a rien publié n'apparaît pas.
     */
    @GetMapping("/agencies/performance")
    public List<com.example.backend.mandate.AgencyPerformanceService.Performance> agencyPerformance(
            @RequestParam List<String> orgIds) {
        return performance.published(orgIds.stream().limit(20).toList());
    }

    /** Agences vérifiées qui couvrent la ville (demande directe). */
    @GetMapping("/agencies")
    public List<AgencyDirectoryService.AgencyCard> agencies(
            @RequestParam String city, @RequestParam(required = false) String transaction) {
        return directory.directory(city, transaction);
    }

    @GetMapping("/mandate-requests")
    public List<MarketplaceViews.OwnerRequest> requests() {
        return marketplace.myRequests();
    }

    @PostMapping("/mandate-requests")
    public MarketplaceViews.OwnerRequest create(@RequestBody MarketplaceViews.RequestCreate body) {
        return marketplace.createRequest(body);
    }

    @GetMapping("/mandate-requests/{id}")
    public MarketplaceViews.OwnerRequest request(@PathVariable Long id) {
        return marketplace.myRequest(id);
    }

    @PostMapping("/mandate-requests/{id}/cancel")
    public MarketplaceViews.OwnerRequest cancel(@PathVariable Long id) {
        return marketplace.cancel(id);
    }

    @PostMapping("/mandate-requests/{id}/open-to-market")
    public MarketplaceViews.OwnerRequest openToMarket(@PathVariable Long id) {
        return marketplace.openToMarket(id);
    }

    @PostMapping("/proposals/{id}/shortlist")
    public MarketplaceViews.OwnerRequest shortlist(@PathVariable Long id) {
        return marketplace.shortlist(id);
    }

    @PostMapping("/proposals/{id}/decline")
    public MarketplaceViews.OwnerRequest decline(@PathVariable Long id) {
        return marketplace.decline(id);
    }

    @GetMapping("/proposals/{id}/messages")
    public MarketplaceViews.Thread thread(@PathVariable Long id) {
        return marketplace.ownerThread(id);
    }

    @PostMapping("/proposals/{id}/messages")
    public MarketplaceViews.Thread send(@PathVariable Long id, @RequestBody MessageBody body) {
        return marketplace.ownerSend(id, body == null ? null : body.body());
    }

    /** Étape 1 de l'acceptation : un code est envoyé au téléphone du propriétaire. */
    @PostMapping("/proposals/{id}/accept/start")
    public Map<String, String> startAccept(@PathVariable Long id, HttpServletRequest http) {
        return Map.of("channel", lifecycle.startAcceptance(id, clientIp(http)));
    }

    /** Étape 2 : le code confirme l'acceptation ; le mandat et le dossier de l'agence naissent. */
    @PostMapping("/proposals/{id}/accept")
    public MarketplaceViews.Mandate accept(@PathVariable Long id, @RequestBody CodeBody body) {
        return lifecycle.accept(id, body == null ? null : body.code());
    }

    @GetMapping("/mandates")
    public List<MarketplaceViews.Mandate> mandates() {
        return lifecycle.ownerMandates();
    }

    // ---------------------------------------------------------------- lot C

    public record InviteBody(String agencyOrgId) {}

    public record EndBody(String reason) {}

    public record ReviewBody(Integer rating, String comment) {}

    /** Les 5 agences les plus pertinentes pour la demande (§ 5.1). */
    @GetMapping("/mandate-requests/{id}/recommended")
    public List<MarketplaceViews.RecommendedAgency> recommended(@PathVariable Long id) {
        return marketplace.recommended(id);
    }

    @PostMapping("/mandate-requests/{id}/invitations")
    public List<MarketplaceViews.RecommendedAgency> invite(
            @PathVariable Long id, @RequestBody InviteBody body) {
        return marketplace.invite(id, body == null ? null : body.agencyOrgId());
    }

    /** Suivi du mandat (UC-P8) : statut, annonces de l'agence, événements visibles. */
    @GetMapping("/mandates/{id}")
    public MarketplaceViews.MandateFollowUp mandate(@PathVariable Long id) {
        return lifecycle.followUp(id);
    }

    /** Document du mandat à lire avant de signer ; le document signé s'il existe. */
    @GetMapping("/mandates/{id}/document")
    public MarketplaceViews.MandateDocument document(@PathVariable Long id) {
        return signatures.ownerDocument(id);
    }

    @GetMapping("/mandates/{id}/signature")
    public MarketplaceViews.MandateSignature signature(@PathVariable Long id) {
        return signatures.ownerStatus(id);
    }

    /** Envoie le code qui signera le mandat au numéro vérifié du propriétaire. */
    @PostMapping("/mandates/{id}/signature/start")
    public Map<String, String> startSignature(@PathVariable Long id, HttpServletRequest http) {
        return Map.of("channel", signatures.startOwnerSignature(id, clientIp(http)));
    }

    public record SignBody(String code, String documentSha256) {}

    /** Signature en ligne du propriétaire avec le code reçu. */
    @PostMapping("/mandates/{id}/signature")
    public MarketplaceViews.MandateSignature sign(
            @PathVariable Long id, @RequestBody SignBody body, HttpServletRequest http) {
        return signatures.ownerSign(
                id,
                body == null ? null : body.code(),
                body == null ? null : body.documentSha256(),
                clientIp(http),
                http.getHeader("User-Agent"));
    }

    @PostMapping("/mandates/{id}/end")
    public MarketplaceViews.MandateFollowUp end(@PathVariable Long id, @RequestBody EndBody body) {
        return lifecycle.endByOwner(id, body == null ? null : body.reason());
    }

    /** Réponse du propriétaire à une offre : accepter, refuser ou contre-proposer (UC-P8). */
    @PostMapping("/mandates/{id}/offers/{offerId}/decision")
    public MarketplaceViews.MandateFollowUp decide(
            @PathVariable Long id,
            @PathVariable Long offerId,
            @RequestBody com.example.backend.mandate.MandateOfferService.DecisionRequest body) {
        return offers.decide(id, offerId, body);
    }

    @PostMapping("/mandates/{id}/review")
    public MarketplaceViews.MandateFollowUp review(
            @PathVariable Long id, @RequestBody ReviewBody body) {
        return lifecycle.review(
                id, body == null ? null : body.rating(), body == null ? null : body.comment());
    }

    /** Demande du badge « Bien vérifié » (titre foncier déclaré). */
    @PostMapping("/properties/{id}/verification")
    public Map<String, String> requestVerification(@PathVariable Long id) {
        return Map.of("verificationStatus", verification.requestPropertyVerification(id));
    }

    private static String clientIp(HttpServletRequest http) {
        String cf = http.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.trim();
        }
        return http.getRemoteAddr();
    }
}
