package com.example.backend.valuation;

import com.example.backend.agents.AgentKey;
import com.example.backend.agents.AgentsService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.PropertyCategory;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.PropertyRepository;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
 * <p>Les comparables se lisent dans toutes les agences : c'est la seule lecture inter-agences de ce
 * service. Ce qui en est gardé, donc tout ce qui peut en sortir, est réduit au moment de l'écriture
 * : pour l'annonce d'un autre annonceur, le quartier, la surface et le prix au m², rien d'autre
 * (EX-AGT-085, R-AGT-20). Il n'y a donc rien à masquer à la lecture.
 *
 * <p>Un agent estime les biens de l'agence ; quand l'agence limite ses agents à leurs dossiers, il
 * n'estime que les annonces qu'il a créées.
 */
@Service
public class ValuationService {

    private static final Collection<AnnonceType> SALE_TYPES = List.of(AnnonceType.SALE);
    private static final Collection<AnnonceType> RENT_TYPES =
            List.of(AnnonceType.RENT, AnnonceType.RENTAL, AnnonceType.LEASE);

    private final ValuationRepository valuations;
    private final AnnonceRepository annonces;
    private final PropertyRepository properties;
    private final OrgScope orgScope;
    private final AgentsService agents;
    private final TeamSettingsService teamSettings;

    public ValuationService(
            ValuationRepository valuations,
            AnnonceRepository annonces,
            PropertyRepository properties,
            OrgScope orgScope,
            AgentsService agents,
            TeamSettingsService teamSettings) {
        this.valuations = valuations;
        this.annonces = annonces;
        this.properties = properties;
        this.orgScope = orgScope;
        this.agents = agents;
        this.teamSettings = teamSettings;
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
     */
    public record View(
            Long id,
            Long annonceId,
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
            List<Map<String, Object>> comparables) {}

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
                        .map(ValuationService::view)
                        .orElse(null);
        return new Page(
                running,
                true,
                defaults(annonce),
                latest,
                valuations.countByOrgIdAndAnnonceId(orgId, annonceId));
    }

    @Transactional(readOnly = true)
    public View get(Long id) {
        String orgId = TenantContext.getOrgId();
        Valuation v =
                valuations
                        .findById(id)
                        .filter(x -> Objects.equals(orgId, x.getOrgId()))
                        .orElseThrow(ValuationService::notFound);
        if (!mine(orgId, annonce(orgId, v.getAnnonceId()))) {
            throw notFound();
        }
        return view(v);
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
        if (!agents.running(orgId, AgentKey.VALUATION)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AGENT_OFF: " + AgentKey.VALUATION.label() + " est éteint pour votre agence.");
        }
        Request r =
                request == null
                        ? new Request(null, null, null, null, null, null, null, null)
                        : request;
        Subject subject = subject(annonce, r);
        ValuationRules.Scope scope = scope(r.scope(), subject);

        // À la précision de la base : la réponse est celle qu'on relira.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        List<Candidate> candidates = candidates(orgId, annonce, subject, scope, now);
        ValuationRules.Result result =
                ValuationRules.estimate(
                        new ValuationRules.Subject(
                                subject.rent(),
                                subject.surface(),
                                subject.floorBand(),
                                subject.condition()),
                        scope,
                        candidates.stream().map(Candidate::comparable).toList());

        Valuation saved =
                valuations.save(
                        Valuation.of(
                                orgId,
                                annonceId,
                                subject,
                                result,
                                result.corrections().stream()
                                        .map(ValuationService::correction)
                                        .toList(),
                                candidates.stream().map(c -> c.kept(subject.rent())).toList(),
                                CurrentUser.id().orElse(null),
                                CurrentUser.displayName().orElse(null),
                                now));
        return view(saved);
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
                blankToNull(districtOf(a, districtsOf(List.of(a)))),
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

    private Subject subject(Annonce annonce, Request r) {
        Defaults d = defaults(annonce);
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
     * Annonces publiées de même type et de même transaction, dans la ville, mises à jour depuis 12
     * mois au plus, une par bien, sans l'annonce estimée ni les autres annonces du même bien
     * (EX-AGT-081). Pour la zone « quartier », celles du quartier seulement.
     */
    private List<Candidate> candidates(
            String orgId,
            Annonce subjectAnnonce,
            Subject subject,
            ValuationRules.Scope scope,
            LocalDateTime now) {
        // Lecture inter-agences : les annonces publiées de toutes les organisations.
        List<Annonce> city =
                orgScope.unfiltered(
                        () ->
                                annonces.findPublishedPricedInCity(
                                        AnnonceStatus.PUBLISHED,
                                        subject.city(),
                                        subject.rent() ? RENT_TYPES : SALE_TYPES));
        Set<String> categories =
                subject.category() == null ? null : PropertyCategory.spellings(subject.category());
        LocalDateTime oldest = now.minusMonths(ValuationRules.MAX_AGE_MONTHS);
        List<Annonce> kept =
                city.stream()
                        .filter(a -> !Objects.equals(a.getId(), subjectAnnonce.getId()))
                        .filter(
                                a ->
                                        subjectAnnonce.getPropertyId() == null
                                                || !Objects.equals(
                                                        a.getPropertyId(),
                                                        subjectAnnonce.getPropertyId()))
                        .filter(
                                a ->
                                        a.getCurrency() == null
                                                || "MAD".equalsIgnoreCase(a.getCurrency()))
                        .filter(
                                a ->
                                        categories == null
                                                || (a.getCategory() != null
                                                        && categories.contains(
                                                                a.getCategory()
                                                                        .trim()
                                                                        .toLowerCase(Locale.ROOT))))
                        .filter(a -> !lastTouched(a).isBefore(oldest))
                        // L'annonce de l'agence d'abord : c'est elle qu'on garde d'un bien publié
                        // par plusieurs agences.
                        .sorted(
                                Comparator.comparing((Annonce a) -> !orgId.equals(a.getOrgId()))
                                        .thenComparing(Annonce::getId))
                        .toList();
        kept = onePerProperty(kept);
        Map<Long, String> districts = districtsOf(kept);
        List<Candidate> out = new ArrayList<>();
        for (Annonce a : kept) {
            String district = districtOf(a, districts);
            if (scope == ValuationRules.Scope.DISTRICT
                    && !subject.district().equalsIgnoreCase(district)) {
                continue;
            }
            boolean own = orgId.equals(a.getOrgId());
            out.add(
                    new Candidate(
                            new ValuationRules.Comparable(
                                    district.isEmpty() ? null : district,
                                    a.getSurface(),
                                    a.getPrice().doubleValue()),
                            own,
                            own ? a.getId() : null,
                            own ? a.getTitle() : null));
        }
        out.sort(
                Comparator.comparingDouble((Candidate c) -> c.comparable().perM2())
                        .thenComparingDouble(c -> c.comparable().surface()));
        return out;
    }

    private static LocalDateTime lastTouched(Annonce a) {
        if (a.getUpdatedAt() != null) {
            return a.getUpdatedAt();
        }
        return a.getCreatedAt() != null ? a.getCreatedAt() : LocalDateTime.MIN;
    }

    /** Un bien publié par plusieurs agences (mandats simples) ne compte qu'une fois. */
    private static List<Annonce> onePerProperty(List<Annonce> list) {
        Set<Long> seen = new HashSet<>();
        List<Annonce> out = new ArrayList<>();
        for (Annonce a : list) {
            if (a.getPropertyId() == null || seen.add(a.getPropertyId())) {
                out.add(a);
            }
        }
        return out;
    }

    private Map<Long, String> districtsOf(List<Annonce> list) {
        List<Long> ids =
                list.stream()
                        .filter(a -> a.getDistrict() == null || a.getDistrict().isBlank())
                        .map(Annonce::getPropertyId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return orgScope.unfiltered(
                () ->
                        properties.findAllById(ids).stream()
                                .filter(x -> x.getDistrict() != null)
                                .collect(
                                        Collectors.toMap(
                                                PropertyEntity::getId,
                                                PropertyEntity::getDistrict,
                                                (a, b) -> a)));
    }

    /**
     * Quartier d'une annonce : celui qu'elle porte, sinon celui de la fiche du bien, sinon
     * l'adresse saisie, comme le fait le repère de prix pour les annonces sans quartier.
     */
    private static String districtOf(Annonce a, Map<Long, String> districts) {
        if (a.getDistrict() != null && !a.getDistrict().isBlank()) {
            return a.getDistrict().trim();
        }
        String d = a.getPropertyId() == null ? null : districts.get(a.getPropertyId());
        String v = d != null ? d : a.getAddress();
        return v == null ? "" : v.trim();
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

    static View view(Valuation v) {
        return new View(
                v.getId(),
                v.getAnnonceId(),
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
                v.getComparables() == null ? List.of() : v.getComparables());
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
