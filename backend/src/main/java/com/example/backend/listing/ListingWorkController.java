package com.example.backend.listing;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Ce qu'il reste à faire sur les annonces, et ce qui se passe autour de l'une d'elles. */
@RestController
@RequestMapping("/api/v1/annonces")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "Listing work", description = "Travail en cours sur les annonces de l'agence")
public class ListingWorkController {

    /**
     * @param buyers acheteurs compatibles, hors écartés
     * @param toNotify à qui le bien n'a pas encore été proposé
     * @param repliesToHandle ont répondu, sans visite planifiée
     * @param missing premier élément obligatoire manquant d'une annonce hors ligne
     * @param photo photo importée à charger avec le jeton, si l'annonce n'a aucun lien de photo
     */
    public record Work(
            Long annonceId,
            int buyers,
            int toNotify,
            int repliesToHandle,
            LocalDateTime nextVisit,
            String missing,
            String photo) {}

    /** {@code priceHint} : suggestion de prix à accepter ou ignorer, vide s'il n'y en a pas. */
    public record Activity(
            List<Visit> visits,
            List<Request> requests,
            Mandate mandate,
            PriceHints.PriceHint priceHint) {}

    /** {@code price} : le prix suggéré que l'agent accepte ; vide, il ignore la suggestion. */
    public record PriceHintAnswer(BigDecimal price) {}

    public record Visit(
            Long appointmentId,
            Long dossierId,
            String clientName,
            LocalDateTime startTime,
            String location) {}

    /** Demande reçue du portail. */
    public record Request(
            Long dossierId, String clientName, String message, LocalDateTime createdAt) {}

    public record Mandate(
            Long id,
            String ownerName,
            String mandateType,
            String status,
            LocalDateTime endsAt,
            String commissionKind,
            BigDecimal commissionValue,
            String commissionPayer) {}

    private final ListingWorkService service;
    private final PriceHints priceHints;

    public ListingWorkController(ListingWorkService service, PriceHints priceHints) {
        this.service = service;
        this.priceHints = priceHints;
    }

    @GetMapping("/work")
    @Operation(summary = "Travail en cours sur une page d'annonces (50 au plus)")
    public List<Work> work(@RequestParam List<Long> ids) {
        return service.work(ids);
    }

    @GetMapping("/{id}/activity")
    @Operation(summary = "Visites à venir, demandes du portail et mandat d'une annonce")
    public Activity activity(@PathVariable Long id) {
        return service.activity(id);
    }

    @PostMapping("/{id}/price-hint")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Accepte ou ignore la suggestion de prix d'une annonce")
    public void answerPriceHint(@PathVariable Long id, @RequestBody PriceHintAnswer answer) {
        priceHints.answer(id, answer.price());
    }
}
