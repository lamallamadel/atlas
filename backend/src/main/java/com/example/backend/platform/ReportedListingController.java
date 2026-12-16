package com.example.backend.platform;

import com.example.backend.platform.PlatformOrganizationController.ReasonRequest;
import com.example.backend.platform.ReportedListingService.ReportedListing;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/reported-listings")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','MODERATOR')")
@Tag(name = "Annonces signalées (plateforme)", description = "Signalements vus par l'équipe Atlas")
public class ReportedListingController {

    private final ReportedListingService listings;

    public ReportedListingController(ReportedListingService listings) {
        this.listings = listings;
    }

    @GetMapping
    @Operation(summary = "Annonces signalées, la plus ancienne attente d'abord")
    public Page<ReportedListing> list(
            @RequestParam(defaultValue = "OPEN") String view,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return listings.list(view, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, 100)));
    }

    @PostMapping("/{annonceId}/suspend")
    @Operation(summary = "Suspendre l'annonce ; le message est montré à l'annonceur")
    @PlatformAction(
            value = "LISTING_SUSPENDED",
            org = "#result.orgId()",
            target = "#annonceId",
            reason = "#body.reason()")
    public ReportedListing suspend(@PathVariable Long annonceId, @RequestBody ReasonRequest body) {
        return listings.suspend(annonceId, body.reason());
    }

    @PostMapping("/{annonceId}/dismiss")
    @Operation(summary = "Écarter les signalements d'une annonce de particulier ; motif interne")
    @PlatformAction(
            value = "REPORT_DISMISSED",
            org = "#result.orgId()",
            target = "#annonceId",
            reason = "#body.reason()")
    public ReportedListing dismiss(@PathVariable Long annonceId, @RequestBody ReasonRequest body) {
        return listings.dismiss(annonceId, body.reason());
    }

    @PostMapping("/{annonceId}/release")
    @Operation(summary = "Lever la suspension ; l'annonceur republie lui-même")
    @PlatformAction(
            value = "LISTING_RELEASED",
            org = "#result.orgId()",
            target = "#annonceId",
            reason = "#body.reason()")
    public ReportedListing release(@PathVariable Long annonceId, @RequestBody ReasonRequest body) {
        return listings.release(annonceId, body.reason());
    }
}
