package com.example.backend.portal.assistant;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.portal.PortalAnnonceSearch;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.ConsentProof;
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
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Assistant du portail, version sans IA (recherche guidée, faits de la fiche, visite, passage de
 * main). Deux modes selon l'hôte de la page :
 *
 * <ul>
 *   <li>{@code ATLAS} sur le portail commun : l'assistant parle au nom d'Atlas, sur les annonces de
 *       toutes les agences et des particuliers ;
 *   <li>{@code AGENCY} sur le domaine propre et vérifié d'une agence : il ne parle que de ses
 *       annonces, et un passage de main sur l'annonce d'une autre agence est refusé.
 * </ul>
 *
 * <p>Chaque agence a son interrupteur, dans l'écran Agents IA : il vaut pour son domaine et pour
 * les visiteurs qui lui sont transmis, d'où qu'ils viennent (SF-33, R-AGT-27). Un plafond de
 * conversations par jour borne l'ouverture des fenêtres, par agence et pour le portail commun
 * ({@link PortalAssistantDays}).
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

    /**
     * @param languages langues dans lesquelles la fenêtre parle, le français d'abord ; sur le
     *     domaine d'une agence, celles que son administrateur a réglées (EX-AGT-047). Vide quand
     *     l'assistant est coupé.
     */
    public record AssistantConfig(
            boolean enabled,
            String mode,
            boolean ai,
            String agencyKey,
            String agencyName,
            List<String> languages) {
        static AssistantConfig off() {
            return new AssistantConfig(false, null, false, null, null, List.of());
        }
    }

    static final List<String> FRENCH_AND_ARABIC = List.of("fr", "ar");
    static final List<String> FRENCH_ONLY = List.of("fr");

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
            @Size(max = 40) String consentVersion,
            @Size(max = 10) String language,
            @Valid Criteria criteria,
            @Size(max = 40) List<@Valid @NotNull Step> steps) {}

    /**
     * Passage de main fait.
     *
     * @param agency nom de l'annonceur montré au visiteur ; null pour un particulier
     * @param orgId organisation qui reçoit le dossier
     * @param created faux quand la demande a complété un dossier déjà ouvert (EX-AGT-043) : le
     *     visiteur était déjà transmis
     * @param advertiser l'annonceur pour la mesure de neutralité : l'agence, ou les particuliers
     *     ensemble ({@link PortalAssistantNeutrality#OWNERS})
     * @param common le visiteur vient du portail commun, pas du domaine d'une agence
     */
    public record Handoff(
            String agency, String orgId, boolean created, String advertiser, boolean common) {}

    /**
     * Recherche faite par la fenêtre.
     *
     * @param cited annonces de la page par annonceur, sur le portail commun seulement ; vide sur le
     *     domaine d'une agence, où la mesure de neutralité n'a pas de sens
     */
    public record Found(Page<PublicAnnonceResponse> page, Map<String, Integer> cited) {}

    /**
     * 409 {@code ASSISTANT_OFF} au passage de main : l'agence de l'annonce ne reçoit pas les
     * visiteurs de l'assistant. Sur le portail commun, le refus est compté pour l'annonceur
     * (EX-AGT-112) ; rien n'est gardé du visiteur.
     */
    public static class HandoffRefused extends ResponseStatusException {
        private final String advertiser;
        private final boolean common;

        HandoffRefused(String advertiser, boolean common) {
            super(
                    HttpStatus.CONFLICT,
                    "ASSISTANT_OFF: l'assistant ne transmet pas de visiteur à cette agence."
                            + " Utilisez le formulaire de contact de la fiche.");
            this.advertiser = advertiser;
            this.common = common;
        }

        public String advertiser() {
            return advertiser;
        }

        public boolean common() {
            return common;
        }
    }

    /** Ce que la recherche de l'assistant accepte : les critères que la fenêtre propose. */
    public record SearchRequest(
            String type,
            String city,
            String district,
            BigDecimal priceMax,
            Integer rooms,
            String agency,
            int page,
            int size,
            String sort) {}

    private final PortalAssistantSettings settings;
    private final PortalAssistantCommonSettings common;
    private final CustomDomainService domains;
    private final AgencyBrandService brands;
    private final PublicLeadService leads;
    private final AgentsService agents;
    private final PortalAssistantDays days;
    private final PortalAnnonceSearch search;
    private final String platformOrgId;

    public PortalAssistantService(
            PortalAssistantSettings settings,
            PortalAssistantCommonSettings common,
            CustomDomainService domains,
            AgencyBrandService brands,
            PublicLeadService leads,
            AgentsService agents,
            PortalAssistantDays days,
            PortalAnnonceSearch search,
            @Value("${atlas.portal.platform-org-id:ORG-001}") String platformOrgId) {
        this.settings = settings;
        this.common = common;
        this.domains = domains;
        this.brands = brands;
        this.leads = leads;
        this.agents = agents;
        this.days = days;
        this.search = search;
        this.platformOrgId = platformOrgId;
    }

    /**
     * La propriété du serveur reste le coupe-circuit général. Sur le domaine d'une agence, la
     * fenêtre n'apparaît que si son administrateur a allumé l'assistant du portail et que rien ne
     * l'arrête (module, forfait, lecture seule, suspension : SF-33, EX-AGT-008, 039, 120 et 122).
     * Sur le portail commun, l'équipe Atlas pilote l'assistant depuis la console de la plateforme
     * (EX-AGT-110) : son interrupteur et son plafond ne touchent pas les domaines des agences.
     *
     * <p>Plafond du jour atteint (EX-AGT-040) : la fenêtre n'est plus proposée, le formulaire de
     * contact des fiches reste.
     */
    @org.springframework.beans.factory.annotation.Value(
            "${atlas.portal-assistant.generative:false}")
    private boolean generative;

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.context.annotation.Lazy
    private com.example.backend.agents.AgentTrials trials;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.ai.AiSettings aiSettings;

    String scope(String host) {
        return agencyOfDomain(host).map(AgencyBrand::orgId).orElse(platformOrgId);
    }

    @org.springframework.beans.factory.annotation.Value(
            "${atlas.portal-assistant.max-call-centimes:0}")
    private int maxCall;

    private boolean aiFor(String org, boolean platform) {
        if (!generative || !aiSettings.available(org) || (platform && !trials.platformPassed(org)))
            return false;
        if (!platform) return agents.aiAllowed(org, AgentKey.PORTAL);
        var state = common.current();
        return maxCall > 0 && state.monthlyBudget() != null && !state.budgetReached();
    }

    @Transactional(readOnly = true)
    public AssistantConfig config(String host) {
        if (!settings.enabled()) {
            return AssistantConfig.off();
        }
        Optional<AgencyBrand> agency = agencyOfDomain(host);
        if (agency.isEmpty()) {
            return !common.enabled() || days.reached(platformOrgId, common.dailyCap())
                    ? AssistantConfig.off()
                    : new AssistantConfig(
                            true,
                            MODE_ATLAS,
                            aiFor(platformOrgId, true),
                            null,
                            null,
                            FRENCH_AND_ARABIC);
        }
        AgencyBrand b = agency.get();
        return agents.running(b.orgId(), AgentKey.PORTAL)
                        && !days.reached(b.orgId(), agents.portalDailyCap(b.orgId()))
                ? new AssistantConfig(
                        true,
                        MODE_AGENCY,
                        aiFor(b.orgId(), false),
                        b.key(),
                        b.name(),
                        agents.portalArabic(b.orgId()) ? FRENCH_AND_ARABIC : FRENCH_ONLY)
                : AssistantConfig.off();
    }

    /**
     * Le visiteur ouvre la fenêtre : l'ouverture est comptée pour le jour, sans rien garder de lui
     * (EX-AGT-040). Sur le domaine d'une agence, elle compte pour l'agence ; ailleurs, pour le
     * portail commun, porté par l'organisation de la plateforme.
     *
     * <p>Refus : 404 quand l'assistant est coupé, ou éteint sur le portail commun par l'équipe
     * Atlas ; 409 {@code ASSISTANT_OFF} quand l'agence du domaine l'a éteint ou ne peut pas le
     * faire travailler ; 429 {@code ASSISTANT_DAILY_CAP} quand le plafond du jour est atteint. Un
     * refus ne compte rien.
     */
    @Transactional
    public void open(String host) {
        if (!settings.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Optional<AgencyBrand> agency = agencyOfDomain(host);
        String orgId = agency.map(AgencyBrand::orgId).orElse(platformOrgId);
        int cap;
        if (agency.isPresent()) {
            if (!agents.running(orgId, AgentKey.PORTAL)) {
                throw assistantOff();
            }
            cap = agents.portalDailyCap(orgId);
        } else {
            if (!common.enabled()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            cap = common.dailyCap();
        }
        if (!days.open(orgId, cap)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "ASSISTANT_DAILY_CAP: l'assistant a atteint son nombre de conversations du"
                            + " jour. Le formulaire de contact des fiches reste ouvert.");
        }
    }

    /**
     * Recherche faite par la fenêtre : celle du portail, avec les mêmes critères et le même tri
     * (R-AGT-05). Sur le domaine d'une agence, le serveur la borne à ses annonces d'après le
     * domaine servi, quoi que l'écran envoie (EX-AGT-034). 404 quand l'assistant est coupé.
     */
    @Transactional(readOnly = true)
    public Found search(SearchRequest request, String host) {
        refuseWhenOff(host);
        Optional<String> domainOrg = domainOrgId(host);
        String agencyOrgId = domainOrg.orElseGet(() -> search.agencyOrgId(request.agency()));
        Map<String, Integer> cited = new LinkedHashMap<>();
        Page<PublicAnnonceResponse> page =
                search.search(
                        query(request, agencyOrgId),
                        // Portail commun seulement : la mesure compare les annonceurs entre eux.
                        domainOrg.isPresent()
                                ? null
                                : seen ->
                                        cited.putAll(PortalAssistantNeutrality.byAdvertiser(seen)));
        return new Found(page, cited);
    }

    private static PortalAnnonceSearch.Query query(SearchRequest request, String agencyOrgId) {
        return new PortalAnnonceSearch.Query(
                null,
                request.city(),
                request.type(),
                null,
                request.priceMax(),
                null,
                null,
                request.rooms(),
                null,
                request.district(),
                agencyOrgId,
                null,
                AnnonceService.MapBounds.of(null, null, null, null),
                request.page(),
                request.size(),
                request.sort());
    }

    /**
     * Le visiteur peut-il être transmis à l'annonceur de cette annonce ? Faux quand son agence a
     * éteint l'assistant ou ne peut pas le faire travailler : la fenêtre renvoie alors au
     * formulaire de contact de la fiche, avant de demander un nom et un téléphone (EX-AGT-039). 404
     * pour une annonce qui n'est pas visible, ou qui n'est pas celle de l'agence du domaine.
     */
    @Transactional(readOnly = true)
    public boolean handoffOpen(Long annonceId, String host) {
        refuseWhenOff(host);
        return receives(visibleOn(annonceId, host));
    }

    /**
     * Crée le dossier dans l'agence de l'annonce. Refus : 404 quand l'assistant est coupé ou que
     * l'annonce n'est pas visible d'ici ; 409 {@code ASSISTANT_OFF} quand l'agence de l'annonce a
     * éteint son assistant, est suspendue, en lecture seule, ou n'a pas le module (R-AGT-27) : ses
     * annonces restent citées, le visiteur passe par le formulaire de contact de la fiche.
     *
     * <p>La preuve d'accord garde la case que la fenêtre a montrée (EX-AGT-042) : le texte qui
     * nomme l'annonceur, écrit par le serveur, et sa version. La fenêtre dit quelle version elle a
     * affichée ; si ce n'est pas celle en vigueur, 400 {@code CONSENT_TEXT_OUTDATED} et rien n'est
     * gardé : le serveur n'atteste pas un texte qu'il n'a pas écrit.
     */
    @Transactional
    public Handoff handoff(HandoffRequest request, String host, String ip, String userAgent) {
        refuseWhenOff(host);
        Annonce annonce = visibleOn(request.annonceId(), host);
        boolean common = domainOrgId(host).isEmpty();
        if (!receives(annonce)) {
            throw new HandoffRefused(PortalAssistantNeutrality.advertiserOf(annonce), common);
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
        boolean owner = isOwner(annonce);
        String agency =
                owner ? null : brands.brand(annonce.getOrgId()).map(AgencyBrand::name).orElse(null);
        PublicLeadService.Received received =
                leads.createOrCompleteLead(
                        lead, ip, userAgent, true, consentShown(request, agency, owner));
        return new Handoff(
                agency,
                annonce.getOrgId(),
                received.created(),
                PortalAssistantNeutrality.advertiserOf(annonce),
                common);
    }

    /**
     * La case cochée, pour la preuve. Sans case cochée, rien ici : {@code CONSENT_REQUIRED} est dit
     * par la création de la demande.
     */
    private static ConsentProof.Shown consentShown(
            HandoffRequest request, String agency, boolean owner) {
        if (!Boolean.TRUE.equals(request.consent())) {
            return null;
        }
        if (!ConsentProof.ASSISTANT_CONTACT_VERSION.equals(request.consentVersion())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "CONSENT_TEXT_OUTDATED: le texte d'accord a changé. Rechargez la page, puis"
                            + " renvoyez votre demande.");
        }
        return new ConsentProof.Shown(
                ConsentProof.assistantContact(
                        ConsentProof.language(request.language()), agency, owner),
                ConsentProof.ASSISTANT_CONTACT_VERSION);
    }

    /**
     * 404 quand l'assistant ne travaille pas ici : coupe-circuit du serveur, ou portail commun
     * éteint par l'équipe Atlas (EX-AGT-110). L'interrupteur du portail commun ne vaut pas sur le
     * domaine d'une agence.
     */
    private void refuseWhenOff(String host) {
        if (!settings.enabled() || (domainOrgId(host).isEmpty() && !common.enabled())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /**
     * Annonce publiée, et celle de l'agence du domaine quand la page est sur un domaine d'agence.
     */
    private Annonce visibleOn(Long annonceId, String host) {
        Annonce annonce =
                leads.findPublicAnnonce(annonceId)
                        .orElseThrow(PortalAssistantService::annonceNotFound);
        Optional<String> domainOrg = domainOrgId(host);
        if (domainOrg.isPresent() && !domainOrg.get().equals(annonce.getOrgId())) {
            // Sur le domaine d'une agence, l'assistant ne parle que de ses annonces.
            throw annonceNotFound();
        }
        return annonce;
    }

    /**
     * L'annonceur reçoit les visiteurs de l'assistant. Une agence : seulement si son assistant du
     * portail travaille. Un particulier n'a pas d'interrupteur : le coupe-circuit général suffit.
     */
    private boolean receives(Annonce annonce) {
        return isOwner(annonce) || agents.running(annonce.getOrgId(), AgentKey.PORTAL);
    }

    private static boolean isOwner(Annonce annonce) {
        return "OWNER".equals(annonce.getPublisherKind());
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
        return domainOrgId(host).flatMap(brands::brand);
    }

    /** Organisation dont le domaine propre, vérifié, sert cette page. */
    private Optional<String> domainOrgId(String host) {
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        return domains.servedDomain(host).map(m -> m.getOrgId());
    }

    private static ResponseStatusException assistantOff() {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "ASSISTANT_OFF: l'assistant ne transmet pas de visiteur à cette agence. Utilisez"
                        + " le formulaire de contact de la fiche.");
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
