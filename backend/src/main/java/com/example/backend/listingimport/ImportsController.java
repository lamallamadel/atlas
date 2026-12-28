package com.example.backend.listingimport;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Imports récents de l'agence et leur annulation en un clic pendant 14 jours (SF-03, EX-CRM-045) ;
 * réservé au responsable (EX-CRM-046).
 */
@RestController
@RequestMapping("/api/v1/imports")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@Tag(name = "Imports", description = "Imports récents et annulation")
public class ImportsController {

    private final ImportCancelService service;

    public ImportsController(ImportCancelService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Imports de contacts, sociétés, leads et dossiers des 14 derniers jours")
    public List<ImportCancelService.RecentImport> recent() {
        return service.recent();
    }

    @PostMapping("/{id}/cancel")
    @Operation(
            summary = "Annuler un import",
            description =
                    "Archive les contacts et dossiers qu'il a créés et efface les sociétés qu'il a"
                            + " créées et que plus rien n'utilise. 409 après 14 jours ou si déjà"
                            + " annulé ; 404 hors de l'agence.")
    public ImportCancelService.Cancelled cancel(@PathVariable Long id) {
        return service.cancel(id);
    }
}
