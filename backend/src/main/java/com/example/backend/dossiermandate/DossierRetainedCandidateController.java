package com.example.backend.dossiermandate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Candidat retenu d'un mandat de location (SF-03 EX-CRM-087 à 089). Ouvert à toutes les agences,
 * comme la fiche du mandat ; le dossier du candidat se lit avec les droits de l'utilisateur.
 */
@RestController
@Tag(name = "Candidat retenu du mandat de location")
public class DossierRetainedCandidateController {

    private final DossierRetainedCandidateService candidates;

    public DossierRetainedCandidateController(DossierRetainedCandidateService candidates) {
        this.candidates = candidates;
    }

    @GetMapping("/api/v1/dossiers/{id:\\d+}/retained-candidate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Candidat retenu d'un mandat de location et avancement de ses pièces")
    public DossierRetainedCandidateService.Retained read(@PathVariable Long id) {
        return candidates.read(id);
    }

    @GetMapping("/api/v1/dossiers/{id:\\d+}/retained-candidate/options")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Dossiers de locataires que l'on peut retenir pour ce mandat")
    public List<DossierRetainedCandidateService.Option> options(
            @PathVariable Long id, @RequestParam(required = false) String q) {
        return candidates.options(id, q);
    }

    @PutMapping("/api/v1/dossiers/{id:\\d+}/retained-candidate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Désigner ou remplacer le candidat retenu",
            description =
                    "Le candidat est un dossier de locataire de l'agence. Les pièces informent :"
                            + " elles ne bloquent aucune étape du mandat.")
    public DossierRetainedCandidateService.Retained retain(
            @PathVariable Long id, @RequestBody DossierRetainedCandidateService.Request request) {
        return candidates.retain(id, request);
    }

    @DeleteMapping("/api/v1/dossiers/{id:\\d+}/retained-candidate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Retirer le candidat retenu")
    public DossierRetainedCandidateService.Retained release(@PathVariable Long id) {
        return candidates.release(id);
    }
}
