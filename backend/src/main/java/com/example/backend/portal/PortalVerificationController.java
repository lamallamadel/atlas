package com.example.backend.portal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Page publique « Vérifié Atlas » : ce qu'Atlas a contrôlé pour une annonce (lien des flux). */
@RestController
@RequestMapping("/api/v1/portal/verification")
public class PortalVerificationController {

    private final ListingVerificationService verification;

    public PortalVerificationController(ListingVerificationService verification) {
        this.verification = verification;
    }

    @GetMapping("/{annonceId}")
    public ListingVerificationService.PublicVerification check(@PathVariable Long annonceId) {
        return verification.check(annonceId);
    }
}
