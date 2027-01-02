package com.example.backend.portal.assistant;

import com.example.backend.controller.PortalPublicController;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Assistant du portail (version sans IA), sans authentification.
 *
 * <ul>
 *   <li>{@code GET /api/v1/portal/assistant/config} : l'assistant est-il ouvert, et pour qui
 *       parle-t-il (Atlas sur le portail commun, l'agence sur son domaine propre).
 *   <li>{@code POST /api/v1/portal/assistant/conversations} : le visiteur ouvre la fenêtre ; 204,
 *       ou 429 {@code ASSISTANT_DAILY_CAP} quand le plafond du jour est atteint.
 *   <li>{@code GET /api/v1/portal/assistant/annonces} : la recherche de la fenêtre, bornée par le
 *       serveur aux annonces de l'agence sur son domaine.
 *   <li>{@code GET /api/v1/portal/assistant/annonces/{id}/handoff} : l'annonceur reçoit-il les
 *       visiteurs de l'assistant ; sinon la fenêtre renvoie au formulaire de contact de la fiche.
 *   <li>{@code POST /api/v1/portal/assistant/handoff} : le visiteur a donné son accord et ses
 *       coordonnées ; un dossier est créé dans l'agence de l'annonce. Le serveur en écrit le texte
 *       d'après les étapes reçues et la fiche publiée : aucune parole de l'assistant ne vient du
 *       navigateur.
 * </ul>
 *
 * <p>Rien de la conversation n'est gardé par le serveur avant le passage de main.
 */
@RestController
@RequestMapping("/api/v1/portal/assistant")
@Tag(name = "Public Portals", description = "Assistant du portail")
public class PortalAssistantController {

    private static final Logger log = LoggerFactory.getLogger(PortalAssistantController.class);

    private final PortalAssistantService assistant;
    private final PortalAssistantDays days;
    private final PortalAssistantNeutrality neutrality;

    public PortalAssistantController(
            PortalAssistantService assistant,
            PortalAssistantDays days,
            PortalAssistantNeutrality neutrality) {
        this.assistant = assistant;
        this.days = days;
        this.neutrality = neutrality;
    }

    @GetMapping("/config")
    @Operation(summary = "Assistant du portail : ouvert ou non, et en quel mode")
    public PortalAssistantService.AssistantConfig config(HttpServletRequest http) {
        return assistant.config(http.getServerName());
    }

    @PostMapping("/conversations")
    @Operation(
            summary = "Ouverture d'une fenêtre de l'assistant du portail",
            description =
                    "Compte l'ouverture pour le jour, sans donnée personnelle. 429"
                            + " ASSISTANT_DAILY_CAP quand le plafond du jour est atteint, 409"
                            + " ASSISTANT_OFF quand l'agence du domaine l'a éteint, 404 quand"
                            + " l'assistant est coupé.")
    public ResponseEntity<Void> open(HttpServletRequest http) {
        String host = http.getServerName();
        try {
            assistant.open(host);
        } catch (DataIntegrityViolationException sameMoment) {
            // Première fenêtre du jour ouverte deux fois en même temps : la ligne existe
            // maintenant, l'appel rejoué compte la fenêtre.
            assistant.open(host);
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/annonces")
    @Operation(
            summary = "Recherche de l'assistant du portail",
            description =
                    "Mêmes critères et même tri que la recherche du portail. Sur le domaine d'une"
                            + " agence, bornée à ses annonces par le serveur.")
    public Page<PublicAnnonceResponse> search(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String district,
            @RequestParam(required = false) BigDecimal priceMax,
            @RequestParam(required = false) Integer rooms,
            @RequestParam(required = false) String agency,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id,desc") String sort,
            HttpServletRequest http) {
        try {
            PortalAssistantService.Found found =
                    assistant.search(
                            new PortalAssistantService.SearchRequest(
                                    type, city, district, priceMax, rooms, agency, page, size,
                                    sort),
                            http.getServerName());
            // Portail commun : les annonces citées sont comptées par annonceur, pour la mesure de
            // neutralité (EX-AGT-111). Rien de la recherche ni du visiteur n'est gardé.
            if (!found.cited().isEmpty()) {
                counted("Annonces citées", () -> neutrality.cited(found.cited()));
            }
            return found.page();
        } finally {
            TenantContext.clear();
        }
    }

    @GetMapping("/annonces/{id}/handoff")
    @Operation(summary = "L'annonceur de cette annonce reçoit-il les visiteurs de l'assistant ?")
    public Map<String, Boolean> handoffOpen(@PathVariable Long id, HttpServletRequest http) {
        return Map.of("open", assistant.handoffOpen(id, http.getServerName()));
    }

    @PostMapping("/handoff")
    @Operation(
            summary = "Passage de main de l'assistant du portail",
            description =
                    "Crée le dossier dans l'agence de l'annonce choisie, avec l'accord « être"
                            + " recontacté » et les échanges sur cette annonce, réécrits par le"
                            + " serveur. 404 quand l'assistant est coupé, 409 ASSISTANT_OFF quand"
                            + " l'agence de l'annonce ne reçoit pas les visiteurs de l'assistant.")
    public ResponseEntity<Map<String, String>> handoff(
            @Valid @RequestBody PortalAssistantService.HandoffRequest request,
            HttpServletRequest http) {
        PortalAssistantService.Handoff done;
        try {
            done =
                    assistant.handoff(
                            request,
                            http.getServerName(),
                            PortalPublicController.clientIp(http),
                            http.getHeader("User-Agent"));
        } catch (PortalAssistantService.HandoffRefused refused) {
            if (refused.common()) {
                counted("Passage de main refusé", () -> neutrality.refused(refused.advertiser()));
            }
            throw refused;
        }
        // Une demande qui complète un dossier ouvert n'est pas un visiteur transmis de plus.
        if (done.created()) {
            counted("Visiteur transmis à " + done.orgId(), () -> days.handoff(done.orgId()));
            if (done.common()) {
                counted(
                        "Visiteur transmis depuis le portail commun",
                        () -> neutrality.handoff(done.advertiser()));
            }
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        done.agency() == null
                                ? Map.of("status", "RECEIVED")
                                : Map.of("status", "RECEIVED", "agency", done.agency()));
    }

    /**
     * Un compteur qui échoue ne doit ni défaire le dossier créé, ni refuser la réponse. La toute
     * première ligne d'un jour peut être créée deux fois en même temps : l'appel est rejoué une
     * fois.
     */
    private void counted(String what, Runnable count) {
        try {
            count.run();
        } catch (DataIntegrityViolationException sameMoment) {
            try {
                count.run();
            } catch (RuntimeException e) {
                log.warn("{} : non compté", what, e);
            }
        } catch (RuntimeException e) {
            log.warn("{} : non compté", what, e);
        }
    }
}
