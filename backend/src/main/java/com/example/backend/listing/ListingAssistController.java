package com.example.backend.listing;

import com.example.backend.entity.enums.AnnonceType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Aide à la saisie d'une annonce : rien n'est enregistré par ces deux routes. */
@RestController
@RequestMapping("/api/v1/annonces/assist")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "Listing assist", description = "Vérifications et texte proposé pendant la saisie")
public class ListingAssistController {

    /** Ce que l'agent a déjà saisi ; tout est facultatif. */
    public record Draft(
            Long annonceId,
            @Size(max = 500) String title,
            @Size(max = 10000) String description,
            @Size(max = 100) String category,
            AnnonceType type,
            @Size(max = 255) String city,
            @Size(max = 255) String district,
            Double surface,
            BigDecimal price,
            Integer rooms,
            Integer bedrooms,
            Integer bathrooms,
            Integer floor,
            Integer totalFloors,
            Integer yearBuilt,
            Double landSurface,
            Boolean furnished,
            @Size(max = 50) String propertyCondition,
            @Size(max = 50) List<@Size(max = 50) String> features,
            Boolean brief) {}

    /** {@code null} quand la vérification n'a pas pu être faite (données manquantes ou brain). */
    public record Checks(Fraud fraud, Duplicate duplicate) {}

    public record Fraud(int score, String statut, List<String> alertes, double pricePerM2) {}

    /** {@code annonceId} vide : aucune annonce ressemblante. */
    public record Duplicate(Long annonceId, String title, Double similarity, String statut) {}

    /** {@code ai} faux : texte monté à partir d'un modèle, sans IA. */
    public record Suggestion(String text, boolean ai) {}

    private final ListingAssistService service;

    public ListingAssistController(ListingAssistService service) {
        this.service = service;
    }

    @PostMapping("/checks")
    @Operation(summary = "Risque de fraude et doublon d'une annonce en cours de saisie")
    public Checks checks(@Valid @RequestBody Draft draft) {
        return service.checks(draft);
    }

    @PostMapping("/description")
    @Operation(
            summary = "Texte de description proposé",
            description =
                    "Écrit à partir de la fiche, et des photos déjà analysées si l'annonce est"
                            + " enregistrée. L'agent relit avant d'utiliser. 503 sans service d'IA")
    public Suggestion description(@Valid @RequestBody Draft draft) {
        return service.description(draft);
    }
}
