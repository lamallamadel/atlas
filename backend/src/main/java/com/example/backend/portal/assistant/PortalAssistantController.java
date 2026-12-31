package com.example.backend.portal.assistant;

import com.example.backend.controller.PortalPublicController;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Assistant du portail, lot 1 (version sans IA), sans authentification.
 *
 * <ul>
 *   <li>{@code GET /api/v1/portal/assistant/config} : l'assistant est-il ouvert, et pour qui
 *       parle-t-il (Atlas sur le portail commun, l'agence sur son domaine propre).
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

    private final PortalAssistantService assistant;

    public PortalAssistantController(PortalAssistantService assistant) {
        this.assistant = assistant;
    }

    @GetMapping("/config")
    @Operation(summary = "Assistant du portail : ouvert ou non, et en quel mode")
    public PortalAssistantService.AssistantConfig config(HttpServletRequest http) {
        return assistant.config(http.getServerName());
    }

    @PostMapping("/handoff")
    @Operation(
            summary = "Passage de main de l'assistant du portail",
            description =
                    "Crée le dossier dans l'agence de l'annonce choisie, avec l'accord « être"
                            + " recontacté » et les échanges sur cette annonce, réécrits par le"
                            + " serveur. 404 quand l'assistant est coupé.")
    public ResponseEntity<Map<String, String>> handoff(
            @Valid @RequestBody PortalAssistantService.HandoffRequest request,
            HttpServletRequest http) {
        String agency =
                assistant.handoff(
                        request,
                        http.getServerName(),
                        PortalPublicController.clientIp(http),
                        http.getHeader("User-Agent"));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        agency == null
                                ? Map.of("status", "RECEIVED")
                                : Map.of("status", "RECEIVED", "agency", agency));
    }
}
