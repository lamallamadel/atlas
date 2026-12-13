package com.example.backend.controller;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.mandate.MandateLifecycleService;
import com.example.backend.mandate.MandateMarketplaceService;
import com.example.backend.mandate.MandateSignatureService;
import com.example.backend.mandate.MarketplaceViews;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Cas d'usage n°1, lot B, côté agence : bourse aux mandats de ses zones, demandes directes,
 * propositions, échanges avec le propriétaire, mandats obtenus. Réservé aux agences vérifiées.
 */
@RestController
@RequestMapping("/api/v1/marketplace")
@PreAuthorize("hasAnyRole('ADMIN','PRO')")
@RequiresFeature(Feature.MODULE_MANDATE_MARKETPLACE)
@Tag(name = "Mandate marketplace", description = "Bourse aux mandats, côté agence")
public class MarketplaceController {

    private final MandateMarketplaceService marketplace;
    private final MandateLifecycleService lifecycle;
    private final com.example.backend.mandate.MandateOfferService offers;
    private final MandateSignatureService signatures;

    public MarketplaceController(
            MandateMarketplaceService marketplace,
            MandateLifecycleService lifecycle,
            com.example.backend.mandate.MandateOfferService offers,
            MandateSignatureService signatures) {
        this.signatures = signatures;
        this.marketplace = marketplace;
        this.lifecycle = lifecycle;
        this.offers = offers;
    }

    public record MessageBody(String body) {}

    @GetMapping("/requests")
    public List<MarketplaceViews.AgencyRequest> market() {
        return marketplace.market();
    }

    @GetMapping("/direct-requests")
    public List<MarketplaceViews.AgencyRequest> direct() {
        return marketplace.directRequests();
    }

    @GetMapping("/requests/{id}")
    public MarketplaceViews.AgencyRequest request(@PathVariable Long id) {
        return marketplace.agencyRequest(id);
    }

    @PostMapping("/requests/{id}/proposals")
    public MarketplaceViews.AgencyRequest propose(
            @PathVariable Long id, @RequestBody MarketplaceViews.ProposalCreate body) {
        return marketplace.propose(id, body);
    }

    @PostMapping("/requests/{id}/decline")
    public MarketplaceViews.AgencyRequest declineDirect(@PathVariable Long id) {
        return marketplace.declineDirect(id);
    }

    @GetMapping("/proposals")
    public List<MarketplaceViews.AgencyProposal> proposals() {
        return marketplace.myProposals();
    }

    @GetMapping("/proposals/{id}")
    public MarketplaceViews.AgencyProposal proposal(@PathVariable Long id) {
        return marketplace.myProposal(id);
    }

    @PostMapping("/proposals/{id}/withdraw")
    public MarketplaceViews.AgencyProposal withdraw(@PathVariable Long id) {
        return marketplace.withdraw(id);
    }

    @GetMapping("/proposals/{id}/messages")
    public MarketplaceViews.Thread thread(@PathVariable Long id) {
        return marketplace.agencyThread(id);
    }

    @PostMapping("/proposals/{id}/messages")
    public MarketplaceViews.Thread send(@PathVariable Long id, @RequestBody MessageBody body) {
        return marketplace.agencySend(id, body == null ? null : body.body());
    }

    @GetMapping("/mandates")
    public List<MarketplaceViews.Mandate> mandates() {
        return lifecycle.agencyMandates();
    }

    @GetMapping("/mandates/{id}")
    public MarketplaceViews.Mandate mandate(@PathVariable Long id) {
        return lifecycle.agencyMandate(id);
    }

    /**
     * Signature du mandat déclarée par l'agence (papier) : mandat actif, dossier « Mandat signé ».
     */
    @PostMapping("/mandates/{id}/signed")
    public MarketplaceViews.Mandate signed(@PathVariable Long id) {
        return lifecycle.markSigned(id);
    }

    /** Document du mandat (généré depuis le modèle, puis figé) ; le document signé s'il existe. */
    @GetMapping("/mandates/{id}/document")
    public MarketplaceViews.MandateDocument document(@PathVariable Long id) {
        return signatures.agencyDocument(id);
    }

    @GetMapping("/mandates/{id}/signature")
    public MarketplaceViews.MandateSignature signature(@PathVariable Long id) {
        return signatures.agencyStatus(id);
    }

    public record AgencySignBody(boolean consent, String documentSha256) {}

    /** Signature en ligne de l'agence depuis son compte (consentement explicite). */
    @PostMapping("/mandates/{id}/signature")
    public MarketplaceViews.MandateSignature sign(
            @PathVariable Long id, @RequestBody AgencySignBody body, HttpServletRequest http) {
        return signatures.agencySign(
                id,
                body != null && body.consent(),
                body == null ? null : body.documentSha256(),
                clientIp(http),
                http.getHeader("User-Agent"));
    }

    public record EndBody(String reason) {}

    /** Fin du mandat par l'agence (UC-P9), motif obligatoire. */
    @PostMapping("/mandates/{id}/end")
    public MarketplaceViews.Mandate end(@PathVariable Long id, @RequestBody EndBody body) {
        return lifecycle.endByAgency(id, body == null ? null : body.reason());
    }

    /** Offres transmises au propriétaire pour ce mandat (UC-P8). */
    @GetMapping("/mandates/{id}/offers")
    public List<MarketplaceViews.Offer> offers(@PathVariable Long id) {
        return offers.agencyOffers(id);
    }

    @PostMapping("/mandates/{id}/offers")
    public List<MarketplaceViews.Offer> submitOffer(
            @PathVariable Long id,
            @RequestBody com.example.backend.mandate.MandateOfferService.OfferRequest body) {
        return offers.submit(id, body);
    }

    @PostMapping("/mandates/{id}/offers/{offerId}/withdraw")
    public List<MarketplaceViews.Offer> withdrawOffer(
            @PathVariable Long id, @PathVariable Long offerId) {
        return offers.withdraw(id, offerId);
    }

    /** Crée (ou retrouve) le brouillon d'annonce de l'agence lié au bien. */
    @PostMapping("/mandates/{id}/annonce")
    public Map<String, Long> annonce(@PathVariable Long id) {
        return lifecycle.createAgencyAnnonce(id);
    }

    private static String clientIp(HttpServletRequest http) {
        String cf = http.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.trim();
        }
        return http.getRemoteAddr();
    }
}
