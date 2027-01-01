package com.example.backend.agents;

import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.portal.assistant.PortalAssistantService;
import com.example.backend.portal.assistant.PortalAssistantService.Criteria;
import com.example.backend.portal.assistant.PortalAssistantService.Step;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Essai d'un agent IA avant de l'allumer (SF-33, UC-AGT2). L'essai ne crée ni dossier, ni message,
 * ni consentement, et ne compte dans aucun chiffre (EX-AGT-020) : ce service ne fait que lire.
 *
 * <p>Lot 1 : l'assistant du portail. L'administrateur ou le manager choisit le mode et la langue
 * (EX-AGT-021) puis converse comme un visiteur ; la conversation reste dans son navigateur, comme
 * sur le portail. Le serveur dit au nom de qui l'assistant parle et, au passage de main, rend le
 * texte qu'il aurait écrit dans le dossier. L'essai des autres agents IA arrive avec leur lot.
 */
@Service
public class AgentPreviewService {

    private static final Set<String> MODES =
            Set.of(PortalAssistantService.MODE_ATLAS, PortalAssistantService.MODE_AGENCY);
    private static final Set<String> LANGUAGES = Set.of("fr", "ar");

    /**
     * @param mode {@code ATLAS} (portail commun) ou {@code AGENCY} (domaine de l'agence)
     * @param language {@code fr} ou {@code ar}
     * @param annonceId annonce du passage de main à essayer ; absent, l'essai ne fait que commencer
     */
    public record PreviewRequest(
            @Size(max = 10) String mode,
            @Size(max = 10) String language,
            Long annonceId,
            @Valid Criteria criteria,
            @Size(max = 40) List<@Valid @NotNull Step> steps) {}

    /**
     * @param publisher à qui la demande aurait été transmise
     * @param text ce que le serveur aurait écrit dans le dossier
     */
    public record Handoff(String publisher, String text) {}

    /**
     * @param language langue dans laquelle l'assistant répond : celle demandée, ou le français en
     *     mode {@code AGENCY} quand l'agence ne propose pas l'arabe sur son domaine
     * @param agencyKey clé publique de l'agence : en mode {@code AGENCY}, la recherche s'y limite
     * @param ai un modèle répondrait ; toujours faux tant que l'assistant du portail est sans IA
     * @param handoff le passage de main essayé ; null quand aucune annonce n'est donnée
     */
    public record Preview(
            AgentKey agent,
            String mode,
            String language,
            String agencyKey,
            String agencyName,
            boolean ai,
            Handoff handoff) {}

    private final AgentsService agents;
    private final AgencyBrandService brands;
    private final PortalAssistantService assistant;

    public AgentPreviewService(
            AgentsService agents, AgencyBrandService brands, PortalAssistantService assistant) {
        this.agents = agents;
        this.brands = brands;
        this.assistant = assistant;
    }

    /** Agents IA dont l'essai existe. */
    static boolean available(AgentKey key) {
        return key == AgentKey.PORTAL;
    }

    /**
     * Refus : 404 {@code AGENT_UNKNOWN} ; 403 {@code FEATURE_DISABLED} si le module est coupé ; 403
     * {@code AGENT_PREVIEW_AGENCY_ONLY} pour l'équipe Atlas ; 409 {@code AGENT_PREVIEW_UNAVAILABLE}
     * pour un agent IA dont l'essai n'existe pas encore ; 400 {@code AGENT_PREVIEW} pour un mode ou
     * une langue inconnus ; 404 {@code ANNONCE_NOT_FOUND} pour une annonce qui n'est pas une
     * annonce publiée de l'agence.
     */
    @Transactional(readOnly = true)
    public Preview preview(String path, PreviewRequest request) {
        String orgId = TenantContext.getOrgId();
        AgentKey key = agents.openAgent(orgId, path);
        if (CurrentUser.hasAnyRole("SUPER_ADMIN")) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "AGENT_PREVIEW_AGENCY_ONLY: l'essai est réservé à l'administrateur et au"
                            + " manager de l'agence.");
        }
        if (!available(key)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AGENT_PREVIEW_UNAVAILABLE: l'essai de « "
                            + key.label()
                            + " » n'existe pas encore.");
        }
        if (request == null
                || !MODES.contains(String.valueOf(request.mode()))
                || !LANGUAGES.contains(String.valueOf(request.language()))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENT_PREVIEW: indiquez le mode (ATLAS ou AGENCY) et la langue (fr ou ar).");
        }
        AgencyBrand brand =
                brands.brand(orgId)
                        .filter(b -> b.key() != null)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "AGENT_PREVIEW_UNAVAILABLE: cette organisation"
                                                        + " n'a pas de page d'agence."));
        Handoff handoff =
                request.annonceId() == null
                        ? null
                        : new Handoff(
                                brand.name(),
                                assistant.handoffTrial(
                                        orgId,
                                        request.annonceId(),
                                        request.criteria(),
                                        request.steps()));
        // EX-AGT-047 : sur son domaine, l'assistant ne parle arabe que si l'agence le propose.
        String language =
                "AGENCY".equals(request.mode()) && !agents.portalArabic(orgId)
                        ? "fr"
                        : request.language();
        return new Preview(
                key, request.mode(), language, brand.key(), brand.name(), false, handoff);
    }
}
