package com.example.backend.pieces;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pièces attendues d'un dossier et réglage de l'agence (SF-03 EX-CRM-058 à 063). Pas de module à
 * activer : ces routes suivent les droits du dossier.
 */
@RestController
@Tag(name = "Pièces attendues", description = "Pièces attendues par type de dossier")
public class DossierPieceController {

    /** Corps de {@code PUT /api/v1/dossier-piece-rules/{caseType}}. */
    public record RulesRequest(List<DossierPieceRuleService.Item> pieces) {}

    private final DossierPieceService pieces;
    private final DossierPieceRuleService rules;

    public DossierPieceController(DossierPieceService pieces, DossierPieceRuleService rules) {
        this.pieces = pieces;
        this.rules = rules;
    }

    @GetMapping("/api/v1/dossiers/{id}/pieces")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Pièces attendues d'un dossier et leur état")
    public DossierPieceService.Pieces pieces(@PathVariable Long id) {
        return pieces.pieces(id);
    }

    @PutMapping("/api/v1/dossiers/{id}/pieces/{code}/seen")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Déclarer une pièce vue sur place")
    public DossierPieceService.Pieces markSeen(@PathVariable Long id, @PathVariable String code) {
        return pieces.markSeen(id, code);
    }

    @DeleteMapping("/api/v1/dossiers/{id}/pieces/{code}/seen")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Retirer la mention « vue sur place »")
    public DossierPieceService.Pieces unmarkSeen(@PathVariable Long id, @PathVariable String code) {
        return pieces.unmarkSeen(id, code);
    }

    @GetMapping("/api/v1/dossier-piece-rules")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Pièces attendues par l'agence, type par type")
    public List<DossierPieceRuleService.TypeRules> rules() {
        return rules.rules();
    }

    // Réglage de l'agence, comme les règles des dossiers : l'administrateur seul.
    @PutMapping("/api/v1/dossier-piece-rules/{caseType}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Régler la liste des pièces attendues d'un type")
    public DossierPieceRuleService.TypeRules replace(
            @PathVariable String caseType, @RequestBody RulesRequest request) {
        return rules.replace(caseType, request == null ? null : request.pieces());
    }

    @DeleteMapping("/api/v1/dossier-piece-rules/{caseType}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revenir au modèle d'Atlas pour un type")
    public DossierPieceRuleService.TypeRules reset(@PathVariable String caseType) {
        return rules.reset(caseType);
    }
}
