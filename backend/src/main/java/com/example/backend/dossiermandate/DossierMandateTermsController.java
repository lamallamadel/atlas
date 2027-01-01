package com.example.backend.dossiermandate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Prix et conditions d'un mandat (SF-03 EX-CRM-070 à 075) : estimation de l'agence et place du prix
 * pour une vente, conditions de location pour une location. Ouvert à toutes les agences, comme la
 * fiche du mandat : aucune donnée personnelle n'y figure.
 */
@RestController
@Tag(name = "Prix et conditions du mandat")
public class DossierMandateTermsController {

    private final DossierMandateTermsService terms;

    public DossierMandateTermsController(DossierMandateTermsService terms) {
        this.terms = terms;
    }

    @GetMapping("/api/v1/dossiers/{id:\\d+}/mandate-terms")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Prix et positionnement (vente) ou conditions de location d'un mandat")
    public DossierMandateTermsService.Terms read(@PathVariable Long id) {
        return terms.read(id);
    }

    @PutMapping("/api/v1/dossiers/{id:\\d+}/mandate-terms")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Enregistrer l'estimation de l'agence ou les conditions de location",
            description =
                    "Vente : la fourchette d'estimation, gardée dans le dossier. Location : les"
                            + " conditions, écrites sur l'annonce du bien.")
    public DossierMandateTermsService.Terms save(
            @PathVariable Long id, @RequestBody DossierMandateTermsService.Request request) {
        return terms.save(id, request);
    }
}
