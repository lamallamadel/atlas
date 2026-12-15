package com.example.backend.referral;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Routes publiques du parrainage (site vitrine) : vérifier un code, candidater au programme
 * partenaires. Le nom du parrain n'est jamais renvoyé.
 */
@RestController
@RequestMapping("/api/v1/portal/referral")
@Tag(name = "Parrainage (public)", description = "Code de parrainage et candidature partenaire")
public class ReferralPublicController {

    private final ReferralService referrals;

    public ReferralPublicController(ReferralService referrals) {
        this.referrals = referrals;
    }

    @GetMapping("/codes/{code}")
    @Operation(summary = "Code valable ? (404 sinon)")
    public ReferralService.CodeCheck check(@PathVariable String code) {
        return referrals.check(code);
    }

    @PostMapping("/partner-applications")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Candidature au programme partenaires")
    public ReferralService.ApplicationResult apply(
            @RequestBody ReferralService.Application application) {
        return referrals.apply(application);
    }
}
