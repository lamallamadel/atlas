package com.example.backend.adoption;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Usage des agences et avis reçus, pour l'équipe de la plateforme. */
@RestController
@RequestMapping("/api/v1/admin/adoption")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Platform adoption", description = "Usage par agence et avis des agences")
public class PlatformAdoptionController {

    private final AgencyUsageService usage;
    private final AgencyFeedbackService reviews;

    public PlatformAdoptionController(AgencyUsageService usage, AgencyFeedbackService reviews) {
        this.usage = usage;
        this.reviews = reviews;
    }

    @GetMapping("/usage")
    @Operation(summary = "Usage per agency over the last 30 days")
    public List<AgencyUsageService.UsageRow> usage() {
        return usage.usage();
    }

    @GetMapping("/reviews")
    @Operation(summary = "Agency reviews, with their publication consent")
    public List<AgencyFeedbackService.PlatformReview> reviews() {
        return reviews.platformReviews();
    }
}
