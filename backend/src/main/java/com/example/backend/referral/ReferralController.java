package com.example.backend.referral;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Parrainage de l'agence courante : Paramètres → Parrainage et bandeau de l'abonnement. */
@RestController
@RequestMapping("/api/v1/referral")
@Tag(name = "Parrainage", description = "Recommander Atlas Immobilier à une autre agence")
public class ReferralController {

    public record Visibility(boolean showName) {}

    private final ReferralService referrals;

    public ReferralController(ReferralService referrals) {
        this.referrals = referrals;
    }

    @GetMapping("/me")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "Code, lien, compteurs et filleuls de l'agence")
    public ReferralService.MeView me() {
        return referrals.me(TenantContext.getOrgId(), CurrentUser.hasAnyRole("ADMIN"));
    }

    @PostMapping("/me/code")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Nouveau code (l'ancien reste valable 30 jours)")
    public ReferralService.MeView regenerate() {
        return referrals.regenerateCode(TenantContext.getOrgId());
    }

    @PutMapping("/me/visibility")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Afficher ou non le nom de l'agence à ses filleuls")
    public ReferralService.MeView visibility(@RequestBody Visibility body) {
        return referrals.setShowName(TenantContext.getOrgId(), body != null && body.showName());
    }

    @GetMapping("/subscription-info")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "Mois offerts en attente et essai prolongé (écran Abonnement)")
    public ReferralService.SubscriptionInfo subscriptionInfo() {
        return referrals.subscriptionInfo(TenantContext.getOrgId());
    }
}
