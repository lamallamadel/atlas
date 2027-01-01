package com.example.backend.valuation;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.ai.AiField;
import com.example.backend.ai.AiSettings;
import com.example.backend.brain.BrainClientService;
import com.example.backend.branding.AgencyBrand;
import com.example.backend.branding.AgencyBrandService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.mandate.MandateMarketplaceService;
import com.example.backend.mandate.MarketplaceViews.EstimableProperty;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.service.TeamSettingsService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Estimation d'un bien de l'agence à partir des prix affichés (SF-33, UC-AGT5). Le calcul est celui
 * de {@link ValuationRules} ; ce service choisit les annonces comparables, garde l'estimation et
 * réduit ce qui sort d'un autre annonceur.
 *
 * <p>Les comparables se lisent dans toutes les organisations, par {@link ComparableReader} : c'est
 * la seule lecture inter-agences de ce service. Ce qui en est gardé, donc tout ce qui peut en
 * sortir, est réduit au moment de l'écriture : pour l'annonce d'un autre annonceur, le quartier, la
 * surface et le prix au m², rien d'autre (EX-AGT-085, R-AGT-20). Il n'y a donc rien à masquer à la
 * lecture.
 *
 * <p>L'argumentaire s'écrit une fois, avec l'estimation. Atlas construit toujours le texte sans IA
 * ; quand l'agence a permis l'IA pour cet agent, un modèle en rédige un autre à partir du calcul
 * seul, et {@link ValuationPitch#check} décide s'il est gardé (EX-AGT-087). Le modèle ne reçoit
 * aucune annonce comparable, donc rien d'un autre annonceur.
 *
 * <p>Un agent estime les biens de l'agence ; quand l'agence limite ses agents à leurs dossiers, il
 * n'estime que les annonces qu'il a créées.
 *
 * <p>Le bien d'une demande de mandat d'un particulier s'estime aussi, avant toute annonce
 * (EX-AGT-091). Le droit de lire la demande est celui de la bourse aux mandats, relu à chaque appel
 * par {@link MandateMarketplaceService}. L'estimation ne garde du particulier que le bien confirmé
 * ; elle appartient à l'agence et se relit sans la demande (EX-AGT-095). Une demande n'a pas
 * d'agent attitré : tout membre de terrain de l'agence l'estime et relit son estimation.
 */
@Service
public class ValuationService {

    private final ValuationRepository valuations;
    private final AnnonceRepository annonces;
    private final ComparableReader comparables;
    private final OrganizationRepository organizations;
    private final OrgScope orgScope;
    private final AgentsService agents;
    private final TeamSettingsService teamSettings;
    private final ValuationPdfRepository pdfs;
    private final BrainClientService brain;
    private final AiSettings aiSettings;
    private final AgencyBrandService brands;
    private final MandateMarketplaceService marketplace;

    @SuppressWarnings("java:S107")
    public ValuationService(
            ValuationRepository valuations,
            AnnonceRepository annonces,
            ComparableReader comparables,
            OrganizationRepository organizations,
            OrgScope orgScope,
            AgentsService agents,
            TeamSettingsService teamSettings,
            ValuationPdfRepository pdfs,
            BrainClientService brain,
            AiSettings aiSettings,
            AgencyBrandService brands,
            MandateMarketplaceService marketplace) {
        this.marketplace = marketplace;
        this.valuations = valuations;
        this.annonces = annonces;
        this.comparables = comparables;
        this.organizations = organizations;
        this.orgScope = orgScope;
        this.agents = agents;
        this.teamSettings = teamSettings;
        this.pdfs = pdfs;
        this.brain = brain;
        this.aiSettings = aiSettings;
        this.brands = brands;
    }

    /**
     * Ce que l'agent confirme avant le calcul. Un champ absent prend la valeur de l'annonce. {@code
     * transaction} : {@code SALE} ou {@code RENT} ; {@code floorBand} : {@code GROUND}, {@code
     * LOW}, {@code HIGH_LIFT}, {@code HIGH_NO_LIFT} ; {@code scope} : {@code DISTRICT} (défaut
     * quand un quartier est donné) ou {@code CITY}.
     */
    public record Request(
            String category,
            String transaction,
            String city,
            String district,
            Double surface,
            String floorBand,
            String condition,
            String scope) {}

    /** Le bien confirmé, tel que l'estimation le garde. */
    record Subject(
            String category,
            boolean rent,
            String city,
            String district,
            double surface,
            ValuationRules.FloorBand floorBand,
            String condition) {}

    /**
     * Ce que le formulaire propose avant la confirmation, lu sur l'annonce. {@code transaction} est
     * null pour une annonce qui n'est ni une vente ni une location.
     */
    public record Defaults(
            String category,
            String transaction,
            String city,
            String district,
            Double surface,
            String floorBand,
            String condition) {}

    /**
     * {@code low}, {@code median}, {@code high}, {@code pricePerM2} et {@code reliability} sont
     * null ensemble quand il y a moins de trois comparables. {@code basis} vaut toujours {@code
     * ASKING_PRICES} : des prix affichés, pas des prix de vente (R-AGT-21).
     *
     * <p>{@code pitch} : l'argumentaire, null sans chiffre. {@code pitchByAi} : il a été rédigé par
     * un modèle et a passé le garde-fou. {@code pitchRejection} : un modèle a rédigé un texte, il a
     * été écarté et {@code pitch} est le texte sans IA ; {@code AMOUNT}, {@code ADVERTISER}, {@code
     * CONTACT} ou {@code LENGTH}.
     *
     * <p>{@code annonceId} est null pour l'estimation du bien d'une demande de mandat. {@code
     * mandateRequestId} n'est rempli que tant que l'agence peut lire cette demande.
     */
    public record View(
            Long id,
            Long annonceId,
            Long mandateRequestId,
            LocalDateTime createdAt,
            String createdByName,
            int rulesVersion,
            String category,
            String transaction,
            String city,
            String district,
            double surface,
            String floorBand,
            String condition,
            String scope,
            int comparablesCount,
            Long low,
            Long median,
            Long high,
            Long pricePerM2,
            String currency,
            String reliability,
            String basis,
            List<Map<String, Object>> corrections,
            List<Map<String, Object>> comparables,
            String pitch,
            boolean pitchByAi,
            String pitchRejection) {}

    /** L'agence qui signe l'avis de valeur : son nom, son logo, ses couleurs, ses coordonnées. */
    public record Letterhead(
            String name,
            String logoDataUri,
            String brandColor,
            String accentColor,
            String addressLine,
            String city,
            String phone,
            String email,
            String website) {}

    /**
     * Ce dont le navigateur a besoin pour fabriquer l'avis de valeur en PDF (T-AGT-01) :
     * l'estimation telle qu'elle est gardée, l'annonce de l'agence et son en-tête. Rien d'un autre
     * annonceur : les comparables y sont sous leur forme réduite (EX-AGT-088). {@code annonceTitle}
     * est null pour l'estimation du bien d'une demande de mandat.
     */
    public record PdfContent(View valuation, String annonceTitle, Letterhead agency) {}

    /** Un PDF produit : qui, quand. */
    public record PdfRecord(
            Long id, Long valuationId, LocalDateTime createdAt, String createdByName) {}

    /**
     * Onglet « Estimation » d'une annonce. {@code running} : l'agent « Estimation du bien »
     * travaille, on peut donc estimer. {@code readable} : faux quand un agent limité à ses dossiers
     * ouvre l'annonce d'un collègue ; rien d'autre n'est alors rendu. {@code latest} : la dernière
     * estimation, lisible même quand l'agent IA est éteint.
     */
    public record Page(
            boolean running, boolean readable, Defaults defaults, View latest, long count) {}

    @Transactional(readOnly = true)
    public Page page(Long annonceId) {
        String orgId = TenantContext.getOrgId();
        boolean running = agents.running(orgId, AgentKey.VALUATION);
        Annonce annonce = annonce(orgId, annonceId);
        if (!mine(orgId, annonce)) {
            return new Page(running, false, null, null, 0);
        }
        View latest =
                valuations
                        .findFirstByOrgIdAndAnnonceIdOrderByCreatedAtDescIdDesc(orgId, annonceId)
                        .map(v -> view(v, null))
                        .orElse(null);
        return new Page(
                running,
                true,
                defaults(annonce),
                latest,
                valuations.countByOrgIdAndAnnonceId(orgId, annonceId));
    }

    /**
     * Bloc « Estimation » d'une demande de mandat. Refus : 403 {@code AGENCY_NOT_VERIFIED} ; 404
     * pour une demande que l'agence ne peut pas lire. {@code defaults} : le bien tel que la demande
     * le donne ; l'étage et l'état n'y sont jamais, l'agent les saisit.
     */
    @Transactional(readOnly = true)
    public Page requestPage(Long requestId) {
        String orgId = TenantContext.getOrgId();
        EstimableProperty property = marketplace.estimableProperty(requestId);
        View latest =
                valuations
                        .findFirstByOrgIdAndMandateRequestIdOrderByCreatedAtDescIdDesc(
                                orgId, requestId)
                        .map(v -> view(v, requestId))
                        .orElse(null);
        return new Page(
                agents.running(orgId, AgentKey.VALUATION),
                true,
                defaults(property),
                latest,
                valuations.countByOrgIdAndMandateRequestId(orgId, requestId));
    }

    @Transactional(readOnly = true)
    public View get(Long id) {
        String orgId = TenantContext.getOrgId();
        return shown(readable(orgId, id));
    }

    /**
     * L'estimation de l'agence, si l'appelant peut la lire. Celle d'une annonce suit l'annonce ;
     * celle d'une demande de mandat appartient à l'agence et se relit sans la demande.
     */
    private Valuation readable(String orgId, Long id) {
        Valuation v = owned(orgId, id);
        if (!v.isOfMandateRequest() && !mine(orgId, annonce(orgId, v.getAnnonceId()))) {
            throw notFound();
        }
        return v;
    }

    /** Le lien vers la demande ne sort que tant que l'agence peut la lire. */
    private View shown(Valuation v) {
        Long requestId = v.getMandateRequestId();
        return view(v, requestId != null && marketplace.agencyReads(requestId) ? requestId : null);
    }

    /**
     * Contenu de l'avis de valeur, pour son aperçu. Refus : 404 comme {@link #get} ; 409 {@code
     * VALUATION_NO_FIGURE} pour une estimation sans chiffre, qui ne donne pas d'avis de valeur.
     */
    @Transactional(readOnly = true)
    public PdfContent pdfContent(Long id) {
        String orgId = TenantContext.getOrgId();
        Valuation v = readable(orgId, id);
        String annonceTitle =
                v.isOfMandateRequest() ? null : annonce(orgId, v.getAnnonceId()).getTitle();
        requireFigure(v);
        Optional<AgencyBrand> brand = brands.brand(orgId);
        Letterhead agency =
                brand.map(
                                b ->
                                        new Letterhead(
                                                b.name(),
                                                brands.logoDataUri(b),
                                                b.brandColor(),
                                                b.accentColor(),
                                                b.addressLine(),
                                                b.city(),
                                                b.phone(),
                                                b.email(),
                                                b.website()))
                        .orElseGet(
                                () ->
                                        new Letterhead(
                                                null, null, null, null, null, null, null, null,
                                                null));
        return new PdfContent(shown(v), annonceTitle, agency);
    }

    /**
     * Garde la trace d'un avis de valeur produit en PDF. Le fichier se fabrique dans le navigateur
     * : cette ligne dit qui l'a sorti et quand, et sert le chiffre de la carte de l'agent IA. Refus
     * : 404 comme {@link #get} ; 409 {@code AGENT_OFF} ; 409 {@code VALUATION_NO_FIGURE}. Rejouer
     * la demande garde une seconde ligne : deux fichiers sont sortis.
     */
    @Transactional
    public PdfRecord recordPdf(Long id) {
        String orgId = TenantContext.getOrgId();
        Valuation v = readable(orgId, id);
        requireRunning(orgId);
        requireFigure(v);
        ValuationPdf saved =
                pdfs.save(
                        ValuationPdf.of(
                                orgId,
                                v.getId(),
                                CurrentUser.id().orElse(null),
                                CurrentUser.displayName().orElse(null),
                                LocalDateTime.now().truncatedTo(ChronoUnit.MICROS)));
        return new PdfRecord(
                saved.getId(), v.getId(), saved.getCreatedAt(), saved.getCreatedByName());
    }

    private Valuation owned(String orgId, Long id) {
        return valuations
                .findById(id)
                .filter(x -> Objects.equals(orgId, x.getOrgId()))
                .orElseThrow(ValuationService::notFound);
    }

    private static void requireFigure(Valuation v) {
        if (v.getMedian() == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "VALUATION_NO_FIGURE: cette estimation n'a pas de chiffre, elle ne donne pas"
                            + " d'avis de valeur.");
        }
    }

    private void requireRunning(String orgId) {
        if (!agents.running(orgId, AgentKey.VALUATION)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AGENT_OFF: " + AgentKey.VALUATION.label() + " est éteint pour votre agence.");
        }
    }

    /**
     * Calcule et garde une estimation. Refus : 404 pour l'annonce d'une autre agence, ou celle d'un
     * collègue pour un agent limité à ses dossiers ; 409 {@code AGENT_OFF} quand l'agent IA ne
     * travaille pas ; 400 {@code VALUATION_INPUT} pour une donnée manquante ou inconnue.
     */
    @Transactional
    public View estimate(Long annonceId, Request request) {
        String orgId = TenantContext.getOrgId();
        Annonce annonce = annonce(orgId, annonceId);
        if (!mine(orgId, annonce)) {
            throw notFound();
        }
        requireRunning(orgId);
        Valuation valuation =
                compute(
                        orgId,
                        defaults(annonce),
                        request,
                        annonce.getId(),
                        annonce.getPropertyId(),
                        Set.of());
        return view(valuations.save(valuation.forAnnonce(annonceId)), null);
    }

    /**
     * Calcule et garde l'estimation du bien d'une demande de mandat (EX-AGT-091). Le type, la
     * transaction et la ville sont ceux de la demande ; le quartier et la surface aussi, l'agent ne
     * les complète que si la demande ne les donne pas ; il saisit l'étage, l'état et la zone. Refus
     * : 403 {@code AGENCY_NOT_VERIFIED} ; 404 pour une demande que l'agence ne peut pas lire ; 409
     * {@code AGENT_OFF} ; 400 {@code VALUATION_INPUT}. Rejouer la demande garde une seconde
     * estimation, comme pour une annonce.
     */
    @Transactional
    public View estimateRequest(Long requestId, Request request) {
        String orgId = TenantContext.getOrgId();
        EstimableProperty property = marketplace.estimableProperty(requestId);
        requireRunning(orgId);
        Defaults d = defaults(property);
        Request r = request == null ? EMPTY : request;
        Request confirmed =
                new Request(
                        null,
                        null,
                        null,
                        d.district() == null ? r.district() : null,
                        d.surface() == null ? r.surface() : null,
                        r.floorBand(),
                        r.condition(),
                        r.scope());
        // Le nom du particulier qui demande n'a pas sa place dans le texte, même sans annonce.
        Set<String> owner =
                property.ownerOrgId() == null ? Set.of() : Set.of(property.ownerOrgId());
        Valuation valuation = compute(orgId, d, confirmed, null, property.propertyId(), owner);
        return view(valuations.save(valuation.forMandateRequest(requestId)), requestId);
    }

    private static final Request EMPTY =
            new Request(null, null, null, null, null, null, null, null);

    /** Le calcul commun à une annonce et à une demande de mandat ; rien n'est encore gardé. */
    private Valuation compute(
            String orgId,
            Defaults defaults,
            Request request,
            Long exceptAnnonceId,
            Long exceptPropertyId,
            Set<String> alsoRefused) {
        Request r = request == null ? EMPTY : request;
        Subject subject = subject(defaults, r);
        ValuationRules.Scope scope = scope(r.scope(), subject);

        // À la précision de la base : la réponse est celle qu'on relira.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        Read read = candidates(orgId, exceptAnnonceId, exceptPropertyId, subject, scope, now);
        List<Candidate> candidates = read.candidates();
        ValuationRules.Result result =
                ValuationRules.estimate(
                        new ValuationRules.Subject(
                                subject.rent(),
                                subject.surface(),
                                subject.floorBand(),
                                subject.condition()),
                        scope,
                        candidates.stream().map(Candidate::comparable).toList());

        Valuation valuation =
                Valuation.of(
                        orgId,
                        subject,
                        result,
                        result.corrections().stream().map(ValuationService::correction).toList(),
                        candidates.stream().map(c -> c.kept(subject.rent())).toList(),
                        CurrentUser.id().orElse(null),
                        CurrentUser.displayName().orElse(null),
                        now);
        Set<String> refused = new java.util.HashSet<>(read.otherOrgs());
        refused.addAll(alsoRefused);
        writePitch(orgId, valuation, refused);
        return valuation;
    }

    // ── L'argumentaire ────────────────────────────────────────────────────────

    /**
     * Écrit l'argumentaire avec l'estimation. Sans chiffre, aucun texte. Le texte sans IA est
     * toujours construit ; celui d'un modèle ne le remplace que s'il passe le garde-fou.
     */
    private void writePitch(String orgId, Valuation v, Set<String> otherOrgs) {
        ValuationPitch.Facts facts = facts(v);
        if (facts == null) {
            return;
        }
        String text = ValuationPitch.plain(facts);
        if (!aiWrites(orgId)) {
            v.withPitch(text, false, null);
            return;
        }
        Optional<String> written = brain.writeValuationPitch(ValuationPitch.modelBody(facts));
        if (written.isEmpty()) {
            v.withPitch(text, false, null);
            return;
        }
        Optional<ValuationPitch.Rejection> rejection =
                ValuationPitch.check(written.get(), facts, advertiserNames(otherOrgs));
        if (rejection.isPresent()) {
            v.withPitch(text, false, rejection.get());
        } else {
            v.withPitch(written.get(), true, null);
        }
    }

    /**
     * L'agence a allumé l'IA pour cet agent et n'a pas coupé à l'IA la lecture de ses annonces ou
     * de leurs prix (R-IA-08) : le calcul vient des deux.
     */
    private boolean aiWrites(String orgId) {
        if (!agents.aiAllowed(orgId, AgentKey.VALUATION)) {
            return false;
        }
        Set<AiField> off = aiSettings.fieldsOff();
        return !off.contains(AiField.LISTINGS) && !off.contains(AiField.PRICE);
    }

    /**
     * Noms des annonceurs dont une annonce a été lue pour ce calcul : le texte n'en cite aucun. Les
     * agences par leur nom de marque, les particuliers par leur nom (EX-AGT-096).
     */
    private Collection<String> advertiserNames(Set<String> otherOrgs) {
        if (otherOrgs.isEmpty()) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        orgScope.unfiltered(() -> brands.brands(otherOrgs)).values().stream()
                .map(AgencyBrand::name)
                .filter(Objects::nonNull)
                .forEach(names::add);
        orgScope.unfiltered(() -> organizations.findByOrgIdIn(otherOrgs)).stream()
                .filter(OrganizationEntity::isOwner)
                .map(OrganizationEntity::getDisplayName)
                .filter(n -> n != null && !n.isBlank())
                .forEach(names::add);
        return names;
    }

    /** Le calcul d'une estimation, tel qu'un texte peut le citer ; null sans chiffre. */
    static ValuationPitch.Facts facts(Valuation v) {
        if (v.getMedian() == null) {
            return null;
        }
        List<ValuationRules.Correction> corrections = new ArrayList<>();
        for (Map<String, Object> c :
                v.getCorrections() == null ? List.<Map<String, Object>>of() : v.getCorrections()) {
            corrections.add(
                    new ValuationRules.Correction(
                            String.valueOf(c.get("code")),
                            c.get("percent") instanceof Number n ? n.doubleValue() : 0,
                            c.get("value") == null ? null : String.valueOf(c.get("value")),
                            c.get("reference") instanceof Number n ? n.doubleValue() : null));
        }
        return new ValuationPitch.Facts(
                "RENT".equals(v.getTransaction()),
                v.getCategory(),
                v.getCity(),
                v.getDistrict(),
                v.getScope(),
                v.getSurface(),
                v.getFloorBand(),
                v.getCondition(),
                v.getLow(),
                v.getMedian(),
                v.getHigh(),
                v.getPricePerM2(),
                v.getComparablesCount(),
                v.getReliability(),
                corrections);
    }

    // ── Le bien ───────────────────────────────────────────────────────────────

    Defaults defaults(Annonce a) {
        String transaction = transactionOf(a.getType());
        ValuationRules.FloorBand band = band(a);
        String condition =
                a.getPropertyCondition() != null
                                && ValuationRules.CONDITIONS.contains(
                                        a.getPropertyCondition().toLowerCase(Locale.ROOT))
                        ? a.getPropertyCondition().toLowerCase(Locale.ROOT)
                        : null;
        return new Defaults(
                blankToNull(a.getCategory()),
                transaction,
                blankToNull(a.getCity()),
                blankToNull(comparables.districtOf(a)),
                a.getSurface() != null && a.getSurface() > 0 ? a.getSurface() : null,
                band == null ? null : band.name(),
                condition);
    }

    /** Étage lu sur l'annonce : l'ascenseur est un de ses équipements. */
    private static ValuationRules.FloorBand band(Annonce a) {
        if (a.getFloor() == null || a.getFloor() < 0) {
            return null;
        }
        if (a.getFloor() == 0) {
            return ValuationRules.FloorBand.GROUND;
        }
        if (a.getFloor() <= 3) {
            return ValuationRules.FloorBand.LOW;
        }
        boolean lift =
                a.getFeatures() != null
                        && a.getFeatures().stream().anyMatch("ascenseur"::equalsIgnoreCase);
        return lift ? ValuationRules.FloorBand.HIGH_LIFT : ValuationRules.FloorBand.HIGH_NO_LIFT;
    }

    /** Le bien d'une demande de mandat : ce que la demande donne, sans étage ni état. */
    private static Defaults defaults(EstimableProperty p) {
        return new Defaults(
                blankToNull(p.propertyType()),
                "RENT".equalsIgnoreCase(p.objective()) ? "RENT" : "SALE",
                blankToNull(p.city()),
                blankToNull(p.district()),
                p.surface() != null && p.surface() > 0 ? p.surface() : null,
                null,
                null);
    }

    private static String transactionOf(AnnonceType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case SALE -> "SALE";
            case RENT, RENTAL, LEASE -> "RENT";
            default -> null;
        };
    }

    private static Subject subject(Defaults d, Request r) {
        String transaction = upper(firstNonBlank(r.transaction(), d.transaction()));
        if (!"SALE".equals(transaction) && !"RENT".equals(transaction)) {
            throw input("Indiquez s'il s'agit d'une vente ou d'une location.");
        }
        String city = firstNonBlank(r.city(), d.city());
        if (city == null) {
            throw input("Indiquez la ville pour estimer ce bien.");
        }
        Double surface = r.surface() != null ? r.surface() : d.surface();
        if (surface == null || surface.isNaN() || surface <= 0) {
            throw input("Indiquez la surface pour estimer ce bien.");
        }
        if (surface > 1_000_000) {
            throw input("La surface indiquée est trop grande.");
        }
        ValuationRules.FloorBand band = null;
        String wantedBand = r.floorBand() != null ? r.floorBand() : d.floorBand();
        if (wantedBand != null && !wantedBand.isBlank()) {
            try {
                band = ValuationRules.FloorBand.valueOf(upper(wantedBand));
            } catch (IllegalArgumentException e) {
                throw input("Étage attendu : GROUND, LOW, HIGH_LIFT ou HIGH_NO_LIFT.");
            }
        }
        String condition = r.condition() != null ? r.condition() : d.condition();
        if (condition != null && !condition.isBlank()) {
            condition = condition.trim().toLowerCase(Locale.ROOT);
            if (!ValuationRules.CONDITIONS.contains(condition)) {
                throw input("État attendu : neuf, bon_etat, a_rafraichir ou a_renover.");
            }
        } else {
            condition = null;
        }
        String category = firstNonBlank(r.category(), d.category());
        // Un champ vidé par l'agent (« ») reste vide : il élargit alors lui-même à la ville.
        String district = r.district() != null ? blankToNull(r.district()) : d.district();
        return new Subject(
                limit(category),
                "RENT".equals(transaction),
                limit(city),
                limit(district),
                surface,
                band,
                condition);
    }

    private static ValuationRules.Scope scope(String wanted, Subject subject) {
        if (wanted != null && !wanted.isBlank()) {
            ValuationRules.Scope scope;
            try {
                scope = ValuationRules.Scope.valueOf(upper(wanted));
            } catch (IllegalArgumentException e) {
                throw input("Zone attendue : DISTRICT ou CITY.");
            }
            if (scope == ValuationRules.Scope.DISTRICT && subject.district() == null) {
                throw input("Indiquez le quartier, ou élargissez à la ville.");
            }
            return scope;
        }
        return subject.district() == null
                ? ValuationRules.Scope.CITY
                : ValuationRules.Scope.DISTRICT;
    }

    // ── Les comparables ───────────────────────────────────────────────────────

    /**
     * Ce qui a été lu pour un calcul : les annonces retenues, et les autres organisations dont une
     * annonce de la ville a été lue.
     */
    private record Read(List<Candidate> candidates, Set<String> otherOrgs) {}

    /** Une annonce retenue : ce que le calcul en lit, et ce que l'estimation en garde. */
    private record Candidate(
            ValuationRules.Comparable comparable, boolean own, Long annonceId, String title) {

        /** Forme gardée. Rien qui désigne l'annonce d'un autre annonceur n'y entre (R-AGT-20). */
        Map<String, Object> kept(boolean rent) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("district", comparable.district());
            out.put("surface", comparable.surface());
            out.put("pricePerM2", ValuationRules.round(comparable.perM2(), rent ? 1 : 10));
            out.put("own", own);
            if (own) {
                out.put("annonceId", annonceId);
                out.put("title", title);
            }
            return out;
        }
    }

    /**
     * Annonces comparables du bien, lues par {@link ComparableReader} comme pour le repère de prix
     * du particulier (EX-AGT-081, EX-AGT-094). Pour la zone « quartier », celles du quartier
     * seulement.
     */
    private Read candidates(
            String orgId,
            Long exceptAnnonceId,
            Long exceptPropertyId,
            Subject subject,
            ValuationRules.Scope scope,
            LocalDateTime now) {
        ComparableReader.Read read =
                comparables.read(
                        new ComparableReader.Query(
                                subject.city(),
                                subject.rent(),
                                subject.category(),
                                exceptAnnonceId,
                                exceptPropertyId,
                                orgId),
                        now);
        List<ComparableReader.Found> kept =
                scope == ValuationRules.Scope.DISTRICT
                        ? read.inDistrict(subject.district())
                        : read.found();
        List<Candidate> out = new ArrayList<>();
        for (ComparableReader.Found f : kept) {
            Annonce a = f.annonce();
            boolean own = orgId.equals(a.getOrgId());
            out.add(
                    new Candidate(
                            new ValuationRules.Comparable(
                                    f.district().isEmpty() ? null : f.district(),
                                    a.getSurface(),
                                    a.getPrice().doubleValue()),
                            own,
                            own ? a.getId() : null,
                            own ? a.getTitle() : null));
        }
        out.sort(
                Comparator.comparingDouble((Candidate c) -> c.comparable().perM2())
                        .thenComparingDouble(c -> c.comparable().surface()));
        Set<String> otherOrgs =
                read.orgsRead().stream().filter(o -> !o.equals(orgId)).collect(Collectors.toSet());
        return new Read(out, otherOrgs);
    }

    // ── Accès ─────────────────────────────────────────────────────────────────

    private Annonce annonce(String orgId, Long annonceId) {
        return annonces.findById(annonceId)
                .filter(a -> Objects.equals(orgId, a.getOrgId()))
                .orElseThrow(ValuationService::notFound);
    }

    /**
     * Toute l'agence, sauf l'agent d'une agence qui limite ses agents à leurs dossiers : il n'a
     * alors que les annonces qu'il a créées.
     */
    private boolean mine(String orgId, Annonce annonce) {
        if (AccessPolicy.currentRole() != AgencyRole.AGENT || !teamSettings.restrictAgents(orgId)) {
            return true;
        }
        return CurrentUser.id().map(id -> id.equals(annonce.getCreatedBy())).orElse(false);
    }

    // ── Réponse ───────────────────────────────────────────────────────────────

    private static Map<String, Object> correction(ValuationRules.Correction c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", c.code());
        out.put("percent", c.percent());
        if (c.value() != null) {
            out.put("value", c.value());
        }
        if (c.reference() != null) {
            out.put("reference", c.reference());
        }
        return out;
    }

    /**
     * @param mandateRequestId la demande de mandat à montrer, ou null : déjà décidé par l'appelant
     */
    static View view(Valuation v, Long mandateRequestId) {
        return new View(
                v.getId(),
                v.getAnnonceId(),
                mandateRequestId,
                v.getCreatedAt(),
                v.getCreatedByName(),
                v.getRulesVersion(),
                v.getCategory(),
                v.getTransaction(),
                v.getCity(),
                v.getDistrict(),
                v.getSurface(),
                v.getFloorBand() == null ? null : v.getFloorBand().name(),
                v.getCondition(),
                v.getScope().name(),
                v.getComparablesCount(),
                v.getLow(),
                v.getMedian(),
                v.getHigh(),
                v.getPricePerM2(),
                "MAD",
                v.getReliability() == null ? null : v.getReliability().name(),
                "ASKING_PRICES",
                v.getCorrections() == null ? List.of() : v.getCorrections(),
                v.getComparables() == null ? List.of() : v.getComparables(),
                pitchOf(v),
                v.isPitchByAi(),
                v.getPitchRejection() == null ? null : v.getPitchRejection().name());
    }

    /**
     * Le texte gardé. Une estimation d'avant l'argumentaire n'en a pas : son texte sans IA se
     * reconstruit du calcul gardé, il est donc le même à chaque lecture.
     */
    private static String pitchOf(Valuation v) {
        if (v.getPitch() != null) {
            return v.getPitch();
        }
        ValuationPitch.Facts facts = facts(v);
        return facts == null ? null : ValuationPitch.plain(facts);
    }

    private static String firstNonBlank(String a, String b) {
        String x = blankToNull(a);
        return x != null ? x : blankToNull(b);
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String upper(String v) {
        return v == null ? null : v.trim().toUpperCase(Locale.ROOT);
    }

    private static String limit(String v) {
        return v == null || v.length() <= 255 ? v : v.substring(0, 255);
    }

    private static ResponseStatusException input(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "VALUATION_INPUT: " + message);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Estimation introuvable.");
    }
}
