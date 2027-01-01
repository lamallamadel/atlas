package com.example.backend.portal.assistant;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.service.CustomDomainService;
import com.example.backend.service.PublicLeadService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assistant du portail, lot 1 : version sans IA (recherche guidée, faits de la fiche, visite,
 * passage de main). Deux modes selon l'hôte de la page :
 *
 * <ul>
 *   <li>{@code ATLAS} sur le portail commun : l'assistant parle au nom d'Atlas, sur les annonces de
 *       toutes les agences et des particuliers ;
 *   <li>{@code AGENCY} sur le domaine propre et vérifié d'une agence : il ne parle que de ses
 *       annonces, et un passage de main sur l'annonce d'une autre agence est refusé.
 * </ul>
 *
 * <p>Aucun modèle de langue n'est appelé dans ce lot ({@code ai} vaut toujours {@code false}). La
 * conversation reste dans le navigateur du visiteur ; le serveur n'en reçoit les étapes qu'avec son
 * accord et ses coordonnées, et écrit lui-même le texte du dossier de l'agence de l'annonce ({@link
 * HandoffText}).
 */
@Service
public class PortalAssistantService {

    public static final String MODE_ATLAS = "ATLAS";
    public static final String MODE_AGENCY = "AGENCY";
    public static final String REQUEST_TYPE = "ASSISTANT";

    /** Place laissée au texte de passage de main dans {@link PortalLeadRequest#getMessage()}. */
    static final int MESSAGE_MAX = 4000;

    public record AssistantConfig(
            boolean enabled, String mode, boolean ai, String agencyKey, String agencyName) {
        static AssistantConfig off() {
            return new AssistantConfig(false, null, false, null, null);
        }
    }

    /** Ce que le visiteur a fait : poser une question prévue, ou taper un texte. */
    public enum StepKind {
        QUESTION,
        TEXT
    }

    /** Sujets auxquels la version sans IA répond, et choix proposés sur une fiche. */
    public enum Topic {
        PRICE,
        SURFACE,
        DISTRICT,
        FEATURES,
        OTHER,
        ADDRESS,
        NEGOTIATION,
        VISIT
    }

    /**
     * Une étape de la conversation, sur une annonce. Le navigateur n'envoie aucune parole de
     * l'assistant : pour une question, seulement son sujet ({@code typed} quand le visiteur l'a
     * tapée au lieu de la choisir) ; pour un texte, ce que le visiteur a tapé.
     */
    public record Step(
            @NotNull StepKind kind,
            Long annonceId,
            Topic topic,
            Boolean typed,
            @Size(max = 600) String text) {}

    /** Critères lus pendant la recherche guidée ; tous facultatifs. */
    public record Criteria(
            @Size(max = 10) String transaction,
            @Size(max = 100) String city,
            @Size(max = 100) String district,
            @PositiveOrZero Long budgetMax,
            @Min(0) @Max(20) Integer rooms) {}

    public record HandoffRequest(
            @NotNull Long annonceId,
            @NotBlank @Size(max = 255) String name,
            @Size(max = 50) String phone,
            @Email @Size(max = 255) String email,
            Boolean consent,
            @Size(max = 10) String language,
            @Valid Criteria criteria,
            @Size(max = 40) List<@Valid @NotNull Step> steps) {}

    private final PortalAssistantSettings settings;
    private final CustomDomainService domains;
    private final AgencyBrandService brands;
    private final PublicLeadService leads;
    private final AgentsService agents;

    public PortalAssistantService(
            PortalAssistantSettings settings,
            CustomDomainService domains,
            AgencyBrandService brands,
            PublicLeadService leads,
            AgentsService agents) {
        this.settings = settings;
        this.domains = domains;
        this.brands = brands;
        this.leads = leads;
        this.agents = agents;
    }

    /**
     * La propriété du serveur reste le coupe-circuit général. Sur le domaine d'une agence, la
     * fenêtre n'apparaît que si son administrateur a allumé l'assistant du portail et que rien ne
     * l'arrête (module, forfait, lecture seule, suspension : SF-33, EX-AGT-008, 120 et 122). Sur le
     * portail commun, l'équipe Atlas pilote l'assistant (lot 6).
     */
    @Transactional(readOnly = true)
    public AssistantConfig config(String host) {
        if (!settings.enabled()) {
            return AssistantConfig.off();
        }
        Optional<AgencyBrand> agency = agencyOfDomain(host);
        if (agency.isEmpty()) {
            return new AssistantConfig(true, MODE_ATLAS, false, null, null);
        }
        AgencyBrand b = agency.get();
        return agents.running(b.orgId(), AgentKey.PORTAL)
                ? new AssistantConfig(true, MODE_AGENCY, false, b.key(), b.name())
                : AssistantConfig.off();
    }

    /**
     * Crée le dossier dans l'agence de l'annonce et renvoie le nom de l'annonceur montré au
     * visiteur (null pour un particulier).
     */
    @Transactional
    public String handoff(HandoffRequest request, String host, String ip, String userAgent) {
        if (!settings.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Annonce annonce =
                leads.findPublicAnnonce(request.annonceId())
                        .orElseThrow(PortalAssistantService::annonceNotFound);
        Optional<AgencyBrand> domainAgency = agencyOfDomain(host);
        if (domainAgency.isPresent() && !domainAgency.get().orgId().equals(annonce.getOrgId())) {
            // Sur le domaine d'une agence, l'assistant ne parle que de ses annonces.
            throw annonceNotFound();
        }
        PortalLeadRequest lead = new PortalLeadRequest();
        lead.setAnnonceId(annonce.getId());
        lead.setRequestType(REQUEST_TYPE);
        lead.setName(request.name());
        lead.setPhone(request.phone());
        lead.setEmail(request.email());
        lead.setConsent(request.consent());
        lead.setLanguage(request.language());
        lead.setMessage(
                handoffText(
                        PublicAnnonceResponse.from(annonce), request.criteria(), request.steps()));
        leads.createLead(lead, ip, userAgent, true);
        if ("OWNER".equals(annonce.getPublisherKind())) {
            return null;
        }
        return brands.brand(annonce.getOrgId()).map(AgencyBrand::name).orElse(null);
    }

    /**
     * Essai du passage de main depuis l'écran Agents IA (SF-33, UC-AGT2 et EX-AGT-020) : le texte
     * que le serveur écrirait dans le dossier, avec les mêmes règles que {@link #handoff}, sans
     * rien créer. Ni dossier, ni message, ni consentement ; aucune coordonnée n'est demandée.
     *
     * <p>L'essai ne porte que sur une annonce publiée de l'agence qui essaie : ce qu'écrirait le
     * dossier d'une autre agence ne la regarde pas. Toute autre annonce répond 404.
     */
    @Transactional(readOnly = true)
    public String handoffTrial(String orgId, Long annonceId, Criteria criteria, List<Step> steps) {
        Annonce annonce =
                leads.findPublicAnnonce(annonceId)
                        .filter(a -> orgId != null && orgId.equals(a.getOrgId()))
                        .orElseThrow(PortalAssistantService::annonceNotFound);
        return handoffText(PublicAnnonceResponse.from(annonce), criteria, steps);
    }

    private Optional<AgencyBrand> agencyOfDomain(String host) {
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        return domains.servedDomain(host).flatMap(m -> brands.brand(m.getOrgId()));
    }

    private static ResponseStatusException annonceNotFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "ANNONCE_NOT_FOUND: cette annonce n'est plus disponible.");
    }

    /**
     * Texte de passage de main lu par l'agent, écrit par le serveur : résumé, critères, puis les
     * échanges sur l'annonce choisie seulement.
     */
    static String handoffText(PublicAnnonceResponse annonce, Criteria criteria, List<Step> steps) {
        return HandoffText.write(annonce, criteria, steps);
    }
}
