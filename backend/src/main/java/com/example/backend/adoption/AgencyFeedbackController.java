package com.example.backend.adoption;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Avis de l'agence sur Atlas Immobilier, donné par son administrateur après 30 jours. */
@RestController
@RequestMapping("/api/v1/agency-feedback")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Agency review", description = "Avis de l'agence et accord de publication")
public class AgencyFeedbackController {

    private final AgencyFeedbackService reviews;

    public AgencyFeedbackController(AgencyFeedbackService reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    @Operation(summary = "Whether to ask the agency for its review now, and its current answer")
    public AgencyFeedbackService.Prompt prompt() {
        return reviews.prompt(TenantContext.getOrgId());
    }

    @PostMapping
    @Operation(
            summary = "Submit the agency review",
            description =
                    "Note de 1 à 5, commentaire facultatif (1000 caractères au plus) et accord de"
                            + " publication explicite. Un nouvel envoi remplace le précédent")
    public AgencyFeedbackService.ReviewView submit(
            @RequestBody AgencyFeedbackService.SubmitRequest request) {
        return reviews.submit(TenantContext.getOrgId(), CurrentUser.id().orElse(null), request);
    }

    @PostMapping("/dismiss")
    @Operation(summary = "Ask again in 30 days")
    public AgencyFeedbackService.Prompt dismiss() {
        return reviews.dismiss(TenantContext.getOrgId(), CurrentUser.id().orElse(null));
    }
}
