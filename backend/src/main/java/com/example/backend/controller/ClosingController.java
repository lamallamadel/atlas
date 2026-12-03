package com.example.backend.controller;

import com.example.backend.closing.ClosingService;
import com.example.backend.closing.CompromisDraftService;
import com.example.backend.dto.DocumentResponse;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.service.DocumentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Dernier kilomètre : conditions suspensives et projet de compromis d'un dossier. */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
@RequiresFeature(Feature.MODULE_CLOSING)
@Tag(name = "Closing", description = "Conditions suspensives et projet de compromis")
public class ClosingController {

    private final ClosingService closing;
    private final CompromisDraftService drafts;
    private final DocumentService documents;
    private final com.example.backend.branding.AgencyDocuments agencyDocuments;

    public ClosingController(
            ClosingService closing,
            CompromisDraftService drafts,
            DocumentService documents,
            com.example.backend.branding.AgencyDocuments agencyDocuments) {
        this.closing = closing;
        this.drafts = drafts;
        this.documents = documents;
        this.agencyDocuments = agencyDocuments;
    }

    @GetMapping("/dossiers/{id}/closing")
    public ClosingService.Closing get(@PathVariable Long id) {
        return closing.forDossier(id);
    }

    @PostMapping("/dossiers/{id}/closing/init")
    public ClosingService.Closing init(
            @PathVariable Long id, @RequestBody(required = false) ClosingService.InitBody body) {
        return closing.initialize(id, body);
    }

    @PostMapping("/dossiers/{id}/closing/conditions")
    public ClosingService.Closing add(
            @PathVariable Long id, @RequestBody ClosingService.ConditionBody body) {
        return closing.add(id, body);
    }

    @PatchMapping("/closing/conditions/{conditionId}")
    public ClosingService.Closing update(
            @PathVariable Long conditionId, @RequestBody ClosingService.UpdateBody body) {
        return closing.update(conditionId, body);
    }

    @DeleteMapping("/closing/conditions/{conditionId}")
    public ClosingService.Closing delete(@PathVariable Long conditionId) {
        return closing.delete(conditionId);
    }

    /** Projet de compromis pré-rempli (aperçu) : champs à compléter et points à vérifier. */
    @GetMapping("/dossiers/{id}/closing/draft")
    public CompromisDraftService.Draft draft(
            @PathVariable Long id, @RequestParam(required = false) Integer depositPercent) {
        return drafts.draft(id, depositPercent);
    }

    /** Enregistre le projet dans les documents du dossier (HTML imprimable, ouvrable dans Word). */
    @PostMapping("/dossiers/{id}/closing/draft/document")
    public DocumentResponse saveDraft(
            @PathVariable Long id, @RequestParam(required = false) Integer depositPercent) {
        CompromisDraftService.Draft draft = drafts.draft(id, depositPercent);
        // Lot 4 : en-tête de l'agence (logo, coordonnées) en haut du projet.
        String letterhead =
                agencyDocuments.letterhead(com.example.backend.util.TenantContext.getOrgId());
        byte[] html =
                CompromisDraftService.html(draft, letterhead).getBytes(StandardCharsets.UTF_8);
        return documents.storeGenerated(
                id,
                "projet-compromis-" + id + "-" + LocalDate.now() + ".html",
                html,
                "text/html",
                CompromisDraftService.CATEGORY);
    }
}
