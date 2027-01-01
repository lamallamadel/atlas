package com.example.backend.valuation;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Estimation d'un bien (SF-33 § 8, lot 4). Ouverte aux membres de terrain de l'agence ; ni le
 * comptable ({@code AccountantScope}) ni le particulier n'y ont accès (EX-AGT-090). Module fermé :
 * 403 {@code FEATURE_DISABLED}.
 */
@RestController
@RequiresFeature(Feature.MODULE_AGENT_VALUATION)
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
public class ValuationController {

    private final ValuationService service;

    public ValuationController(ValuationService service) {
        this.service = service;
    }

    /** Onglet « Estimation » : ce que le formulaire propose et la dernière estimation. */
    @GetMapping("/api/v1/annonces/{id}/valuations")
    public ValuationService.Page page(@PathVariable Long id) {
        return service.page(id);
    }

    @PostMapping("/api/v1/annonces/{id}/valuations")
    @ResponseStatus(HttpStatus.CREATED)
    public ValuationService.View estimate(
            @PathVariable Long id, @RequestBody(required = false) ValuationService.Request body) {
        return service.estimate(id, body);
    }

    @GetMapping("/api/v1/valuations/{id}")
    public ValuationService.View get(@PathVariable Long id) {
        return service.get(id);
    }

    /** Contenu de l'avis de valeur : le navigateur en fait l'aperçu et le PDF (T-AGT-01). */
    @GetMapping("/api/v1/valuations/{id}/pdf")
    public ValuationService.PdfContent pdfContent(@PathVariable Long id) {
        return service.pdfContent(id);
    }

    /**
     * Un avis de valeur sort en PDF : la trace en est gardée avant que le fichier soit fabriqué.
     */
    @PostMapping("/api/v1/valuations/{id}/pdf")
    @ResponseStatus(HttpStatus.CREATED)
    public ValuationService.PdfRecord recordPdf(@PathVariable Long id) {
        return service.recordPdf(id);
    }
}
