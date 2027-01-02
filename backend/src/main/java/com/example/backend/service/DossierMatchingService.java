package com.example.backend.service;

import com.example.backend.ai.AiField;
import com.example.backend.ai.AiSettings;
import com.example.backend.ai.EvidenceLevel;
import com.example.backend.ai.NameMask;
import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.dto.MatchRequest;
import com.example.backend.brain.dto.MatchResponse;
import com.example.backend.dto.BuyerMatchResponse;
import com.example.backend.dto.CriteriaSuggestionResponse;
import com.example.backend.dto.DossierMatchesResponse;
import com.example.backend.dto.DossierSearchCriteria;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MessageEntity;
import com.example.backend.entity.enums.AnnonceFeature;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.MessageDirection;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MessageRepository;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Critères de recherche d'un dossier et biens correspondants. Le calcul (filtres + score
 * explicable) est fait par le brain ; ce service prépare les données et enrichit le résultat.
 */
@Service
public class DossierMatchingService {

    public enum Scope {
        /** Annonces actives, publiées et brouillons. */
        ALL(Set.of(AnnonceStatus.PUBLISHED, AnnonceStatus.DRAFT)),
        /** Brouillons uniquement : biens pas encore diffusés. */
        OFF_MARKET(Set.of(AnnonceStatus.DRAFT));

        final Set<AnnonceStatus> statuses;

        Scope(Set<AnnonceStatus> statuses) {
            this.statuses = statuses;
        }
    }

    /** Tous les biens classés : un bien affiché doit toujours pouvoir être retenu. */
    private static final int MAX_RESULTS = 200;

    static final Set<String> TRANSACTION_TYPES =
            Set.of("SALE", "RENT", "RENTAL", "LEASE", "EXCHANGE");
    private static final Set<String> RENTALS = Set.of("RENT", "RENTAL", "LEASE", "SEASONAL");
    static final Set<String> CONDITIONS = Set.of("neuf", "bon_etat", "a_rafraichir", "a_renover");

    /**
     * Le type du dossier dit ce que la personne cherche (SF-03 EX-CRM-055) : un dossier d'achat ne
     * se rapproche pas d'une location, ni un dossier de location d'un bien à vendre. Un prospect,
     * dont le projet n'est pas précisé, reste ouvert aux deux. Un type de transaction écrit dans
     * les critères prime toujours : le brain le vérifie lui-même.
     */
    public static boolean seeks(Dossier dossier, AnnonceType type) {
        if (type == null || !transactionTypes(dossier).isEmpty()) {
            return true;
        }
        return suits(dossier.getCaseType(), type);
    }

    private static boolean suits(String caseType, AnnonceType type) {
        if (caseType == null) {
            return true;
        }
        boolean rent = RENTALS.contains(type.name());
        return switch (caseType) {
            case "CRM_LEAD_BUY" -> !rent;
            case "CRM_LEAD_RENT" -> rent;
            default -> true;
        };
    }

    private static List<String> transactionTypes(Dossier dossier) {
        Map<String, Object> stored = dossier.getSearchCriteria();
        return stored == null ? List.of() : asStringList(stored.get("transactionTypes"));
    }

    private static List<Annonce> sought(Dossier dossier, List<Annonce> candidates) {
        return candidates.stream().filter(a -> seeks(dossier, a.getType())).toList();
    }

    /**
     * Type du dossier précisé (SF-03 EX-CRM-057) : le type de transaction des critères suit ce
     * choix, et les biens de l'autre projet ne sont plus rapprochés de ce client. Un bien écarté,
     * proposé ou visité garde son histoire.
     */
    @Transactional
    public void caseTypeChanged(Dossier dossier) {
        List<String> before = transactionTypes(dossier);
        if (!before.isEmpty()) {
            boolean rent = "CRM_LEAD_RENT".equals(dossier.getCaseType());
            List<String> kept = before.stream().filter(t -> RENTALS.contains(t) == rent).toList();
            Map<String, Object> criteria = new LinkedHashMap<>(dossier.getSearchCriteria());
            criteria.put(
                    "transactionTypes", kept.isEmpty() ? List.of(rent ? "RENT" : "SALE") : kept);
            dossier.setSearchCriteria(criteria);
            dossier.setSearchCriteriaUpdatedAt(LocalDateTime.now());
            dossierRepository.save(dossier);
        }
        List<AnnonceDossierMatch> untouched =
                matchRepository
                        .findByOrgIdAndDossierIdOrderByScoreDescIdAsc(
                                dossier.getOrgId(), dossier.getId())
                        .stream()
                        .filter(m -> !m.hasHistory())
                        .toList();
        Map<Long, AnnonceType> types = new HashMap<>();
        annonceRepository
                .findAllById(untouched.stream().map(AnnonceDossierMatch::getAnnonceId).toList())
                .forEach(a -> types.put(a.getId(), a.getType()));
        matchRepository.deleteAll(
                untouched.stream()
                        .filter(m -> types.get(m.getAnnonceId()) != null)
                        .filter(m -> !suits(dossier.getCaseType(), types.get(m.getAnnonceId())))
                        .toList());
    }

    private final DossierRepository dossierRepository;
    private final AnnonceRepository annonceRepository;
    private final MessageRepository messageRepository;
    private final BrainClientService brainClientService;
    private final AnnonceDossierMatchRepository matchRepository;
    private final ObjectMapper objectMapper;
    private final AiSettings ai;

    public DossierMatchingService(
            DossierRepository dossierRepository,
            AnnonceRepository annonceRepository,
            MessageRepository messageRepository,
            @Autowired(required = false) @Nullable BrainClientService brainClientService,
            ObjectMapper objectMapper,
            AnnonceDossierMatchRepository matchRepository,
            AiSettings ai) {
        this.dossierRepository = dossierRepository;
        this.annonceRepository = annonceRepository;
        this.messageRepository = messageRepository;
        this.brainClientService = brainClientService;
        this.objectMapper = objectMapper;
        this.matchRepository = matchRepository;
        this.ai = ai;
    }

    private Dossier requireDossier(Long dossierId) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        Dossier dossier =
                dossierRepository
                        .findById(dossierId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found: " + dossierId));
        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found: " + dossierId);
        }
        return dossier;
    }

    @Transactional(readOnly = true)
    public Optional<DossierSearchCriteria> getCriteria(Long dossierId) {
        return toCriteria(requireDossier(dossierId).getSearchCriteria());
    }

    @Transactional
    public DossierSearchCriteria saveCriteria(Long dossierId, DossierSearchCriteria criteria) {
        validate(criteria);
        Dossier dossier = requireDossier(dossierId);
        DossierSearchCriteria clean = normalize(criteria);
        @SuppressWarnings("unchecked")
        Map<String, Object> asMap = objectMapper.convertValue(clean, Map.class);
        dossier.setSearchCriteria(asMap);
        dossier.setSearchCriteriaUpdatedAt(LocalDateTime.now());
        dossierRepository.save(dossier);
        return clean;
    }

    /**
     * Biens correspondant aux critères. Vide si le dossier n'a pas de critères ; {@code
     * Optional.empty()} si le brain est indisponible.
     */
    @Transactional(readOnly = true)
    public Optional<DossierMatchesResponse> findMatches(Long dossierId, Scope scope, int limit) {
        Dossier dossier = requireDossier(dossierId);
        Optional<DossierSearchCriteria> criteria = toCriteria(dossier.getSearchCriteria());
        if (criteria.isEmpty() || criteria.get().isEmpty()) {
            throw new IllegalArgumentException("Renseignez au moins un critère de recherche");
        }
        List<Annonce> candidates =
                sought(
                        dossier,
                        annonceRepository.findTop300ByOrgIdAndStatusInOrderByCreatedAtDesc(
                                dossier.getOrgId(), scope.statuses));
        if (candidates.isEmpty()) {
            return Optional.of(
                    new DossierMatchesResponse(
                            scope.name(),
                            0,
                            Map.of(),
                            List.of(),
                            dossier.getSearchCriteriaUpdatedAt(),
                            List.of()));
        }
        Optional<MatchResponse> brain = callBrain(dossier, criteria.get(), candidates, limit);
        if (brain.isEmpty()) {
            return Optional.empty();
        }

        Map<Long, Annonce> byId =
                candidates.stream().collect(Collectors.toMap(Annonce::getId, Function.identity()));
        Map<Long, AnnonceDossierMatch> links =
                matchRepository
                        .findByOrgIdAndDossierIdOrderByScoreDescIdAsc(dossier.getOrgId(), dossierId)
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        AnnonceDossierMatch::getAnnonceId,
                                        Function.identity(),
                                        (x, y) -> x));
        List<DossierMatchesResponse.Match> matches = new ArrayList<>();
        for (Map<String, Object> m : brain.get().getMatches()) {
            Annonce a = byId.get(asLong(m.get("bien_id")));
            if (a == null) {
                continue;
            }
            matches.add(
                    new DossierMatchesResponse.Match(
                            a.getId(),
                            a.getTitle(),
                            a.getCity(),
                            a.getCategory(),
                            a.getType() != null ? a.getType().name() : null,
                            a.getStatus() != null ? a.getStatus().name() : null,
                            a.getPrice(),
                            a.getCurrency(),
                            a.getSurface(),
                            firstPhoto(a),
                            asInt(m.get("score_match")),
                            asStringList(m.get("raisons")),
                            asStringList(m.get("alertes")),
                            visionProfile(a) != null,
                            Optional.ofNullable(links.get(a.getId()))
                                    .map(l -> ReverseMatchingService.view(l, dossier))
                                    .orElse(null)));
        }
        return Optional.of(
                new DossierMatchesResponse(
                        scope.name(),
                        candidates.size(),
                        brain.get().getExclus() != null ? brain.get().getExclus() : Map.of(),
                        matches,
                        dossier.getSearchCriteriaUpdatedAt(),
                        excludedItems(brain.get(), byId)));
    }

    private static List<DossierMatchesResponse.Excluded> excludedItems(
            MatchResponse brain, Map<Long, Annonce> byId) {
        if (brain.getBiensExclus() == null) {
            return List.of();
        }
        return brain.getBiensExclus().stream()
                .filter(x -> byId.containsKey(asLong(x.get("bien_id"))))
                .map(
                        x -> {
                            Annonce a = byId.get(asLong(x.get("bien_id")));
                            return new DossierMatchesResponse.Excluded(
                                    a.getId(), a.getTitle(), String.valueOf(x.get("raison")));
                        })
                .toList();
    }

    /**
     * L'agent retient un bien pour ce client : la correspondance (la même que sur la fiche de
     * l'annonce) est créée si elle n'existe pas. Vide si le brain est indisponible.
     */
    @Transactional
    public Optional<BuyerMatchResponse> choose(Long dossierId, Long annonceId) {
        Dossier dossier = requireDossier(dossierId);
        Optional<AnnonceDossierMatch> existing =
                matchRepository.findByOrgIdAndDossierIdAndAnnonceId(
                        dossier.getOrgId(), dossierId, annonceId);
        if (existing.isPresent()) {
            AnnonceDossierMatch m = existing.get();
            m.setStatus(AnnonceDossierMatch.STATUS_SEEN);
            return Optional.of(ReverseMatchingService.view(matchRepository.save(m), dossier));
        }
        Optional<DossierMatchesResponse> found = findMatches(dossierId, Scope.ALL, MAX_RESULTS);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        DossierMatchesResponse.Match match =
                found.get().matches().stream()
                        .filter(x -> annonceId.equals(x.annonceId()))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Ce bien ne correspond pas aux critères du client"));
        AnnonceDossierMatch m = new AnnonceDossierMatch();
        m.setOrgId(dossier.getOrgId());
        m.setAnnonceId(annonceId);
        m.setDossierId(dossierId);
        m.setScore(match.score());
        m.setReasons(match.reasons());
        m.setAlerts(match.alerts());
        m.setStatus(AnnonceDossierMatch.STATUS_SEEN);
        return Optional.of(ReverseMatchingService.view(matchRepository.save(m), dossier));
    }

    /**
     * Réponse brute du brain (ancien endpoint match-off-market) ; null si pas de critère ou brain
     * indisponible.
     */
    @Transactional(readOnly = true)
    public MatchResponse rawOffMarketMatch(Long dossierId) {
        Dossier dossier = requireDossier(dossierId);
        Optional<DossierSearchCriteria> criteria = toCriteria(dossier.getSearchCriteria());
        if (criteria.isEmpty() || criteria.get().isEmpty()) {
            return null;
        }
        List<Annonce> candidates =
                sought(
                        dossier,
                        annonceRepository.findTop300ByOrgIdAndStatusInOrderByCreatedAtDesc(
                                dossier.getOrgId(), Scope.OFF_MARKET.statuses));
        return callBrain(dossier, criteria.get(), candidates, 50).orElse(null);
    }

    private Optional<MatchResponse> callBrain(
            Dossier dossier, DossierSearchCriteria criteria, List<Annonce> candidates, int limit) {
        if (brainClientService == null) {
            return Optional.empty();
        }
        MatchRequest request = new MatchRequest();
        request.setClientId(dossier.getId());
        request.setCriteres(toBrainCriteria(criteria));
        request.setBiens(candidates.stream().map(DossierMatchingService::toBien).toList());
        request.setLimit(Math.max(1, Math.min(limit, 200)));
        return brainClientService.calculateMatch(request);
    }

    static final int MAX_MESSAGES = 50;
    static final int MAX_TEXT_LENGTH = 4000;

    /**
     * Critères suggérés à partir des notes du dossier et des derniers messages REÇUS du client.
     * Rien n'est enregistré : l'agent relit la suggestion et l'applique au formulaire.
     */
    @Transactional(readOnly = true)
    public Optional<CriteriaSuggestionResponse> suggestCriteria(Long dossierId) {
        Dossier dossier = requireDossier(dossierId);
        List<Map<String, Object>> textes = new ArrayList<>();
        AiSettings.State settings = ai.of(dossier.getOrgId());
        // Sans IA allumée, seules les règles d'Atlas lisent ces textes : aucun champ à retirer.
        Set<AiField> off = settings.generative() ? settings.off() : Set.of();
        NameMask mask = NameMask.lettered();
        mask.register(dossier.getLeadName(), NameMask.CLIENT);
        int notes = 0;
        if (!off.contains(AiField.NOTES)
                && dossier.getNotes() != null
                && !dossier.getNotes().isBlank()) {
            textes.add(Map.of("source", "notes", "texte", mask.mask(truncate(dossier.getNotes()))));
            notes = 1;
        }
        List<MessageEntity> inbound =
                messageRepository
                        .findByDossierIdWithFilters(
                                dossierId,
                                null,
                                MessageDirection.INBOUND,
                                null,
                                null,
                                PageRequest.of(
                                        0, MAX_MESSAGES, Sort.by(Sort.Direction.DESC, "timestamp")))
                        .getContent();
        int messages = 0;
        for (int i = inbound.size() - 1; i >= 0; i--) { // ordre chronologique
            MessageEntity m = inbound.get(i);
            String text =
                    m.getContent() != null && !m.getContent().isBlank()
                            ? m.getContent()
                            : m.getTextContent();
            if (!off.contains(AiField.MESSAGES) && text != null && !text.isBlank()) {
                String source =
                        m.getChannel() != null ? m.getChannel().name().toLowerCase() : "message";
                textes.add(Map.of("source", source, "texte", mask.mask(truncate(text))));
                messages++;
            }
        }
        if (textes.isEmpty()) {
            throw new IllegalArgumentException("Aucune note ni message du client à analyser");
        }
        if (brainClientService == null) {
            return Optional.empty();
        }
        Optional<Map<String, Object>> brain =
                brainClientService.extractCriteria(Map.of("textes", textes));
        if (brain.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> criteres = asMap(brain.get().get("criteres"));
        Map<String, Object> preuves = asMap(brain.get().get("preuves"));
        Map<String, String> evidence = new LinkedHashMap<>();
        preuves.forEach((k, v) -> evidence.put(toCamel(k), mask.unmask(String.valueOf(v))));
        Map<String, Object> camel = new LinkedHashMap<>();
        criteres.forEach((k, v) -> camel.put(toCamel(k), v));
        DossierSearchCriteria suggestion =
                objectMapper.convertValue(camel, DossierSearchCriteria.class);
        return Optional.of(
                new CriteriaSuggestionResponse(
                        suggestion,
                        evidence,
                        levels(brain.get()),
                        String.valueOf(brain.get().getOrDefault("moteur", "inconnu")),
                        notes,
                        messages));
    }

    /** Niveau de chaque champ, d'après l'appui renvoyé par le brain. */
    private static Map<String, EvidenceLevel> levels(Map<String, Object> brain) {
        Map<String, EvidenceLevel> out = new LinkedHashMap<>();
        Map<String, Object> support = asMap(brain.get("appuis"));
        asMap(brain.get("criteres"))
                .keySet()
                .forEach(
                        k -> {
                            Map<String, Object> s = asMap(support.get(k));
                            out.put(
                                    toCamel(k),
                                    EvidenceLevel.of(
                                            s.get("source") instanceof String src ? src : null,
                                            Boolean.TRUE.equals(s.get("regles")),
                                            Boolean.TRUE.equals(s.get("contredit"))));
                        });
        return out;
    }

    private static String truncate(String s) {
        return s.length() > MAX_TEXT_LENGTH ? s.substring(0, MAX_TEXT_LENGTH) : s;
    }

    static String toCamel(String snake) {
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (char c : snake.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    // ─── Conversions ─────────────────────────────────────────────────────────

    static void validate(DossierSearchCriteria c) {
        if (c == null || c.isEmpty()) {
            throw new IllegalArgumentException("Renseignez au moins un critère de recherche");
        }
        if (c.budgetMin() != null
                && c.budgetMax() != null
                && c.budgetMin().compareTo(c.budgetMax()) > 0) {
            throw new IllegalArgumentException("Le budget minimum dépasse le budget maximum");
        }
        if (c.surfaceMin() != null && c.surfaceMax() != null && c.surfaceMin() > c.surfaceMax()) {
            throw new IllegalArgumentException("La surface minimum dépasse la surface maximum");
        }
        if (c.transactionTypes() != null) {
            for (String t : c.transactionTypes()) {
                if (t == null || !TRANSACTION_TYPES.contains(t.toUpperCase())) {
                    throw new IllegalArgumentException("Type de transaction inconnu : " + t);
                }
            }
        }
        if (c.acceptedConditions() != null) {
            for (String s : c.acceptedConditions()) {
                if (!CONDITIONS.contains(s)) {
                    throw new IllegalArgumentException("État inconnu : " + s);
                }
            }
        }
    }

    /** Supprime les entrées vides et les doublons. */
    static DossierSearchCriteria normalize(DossierSearchCriteria c) {
        return new DossierSearchCriteria(
                clean(c.transactionTypes(), true),
                clean(c.categories(), true),
                clean(c.cities(), false),
                c.budgetMin(),
                c.budgetMax(),
                c.surfaceMin(),
                c.surfaceMax(),
                c.furnished(),
                clean(c.equipments(), false),
                clean(c.acceptedConditions(), false),
                c.roomsMin(),
                c.bedroomsMin(),
                c.petsRequired(),
                clean(c.districts(), false),
                c.hasCenter() ? c.centerLat() : null,
                c.hasCenter() ? c.centerLng() : null,
                c.hasCenter() ? c.maxDistanceKm() : null);
    }

    private static List<String> clean(List<String> values, boolean upper) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .filter(v -> v != null && !v.isBlank())
                .map(v -> upper ? v.trim().toUpperCase() : v.trim())
                .distinct()
                .toList();
    }

    private Optional<DossierSearchCriteria> toCriteria(Map<String, Object> stored) {
        if (stored == null || stored.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(objectMapper.convertValue(stored, DossierSearchCriteria.class));
    }

    public static Map<String, Object> toBrainCriteria(DossierSearchCriteria c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("transaction_types", nullToEmpty(c.transactionTypes()));
        m.put("categories", nullToEmpty(c.categories()));
        m.put("cities", nullToEmpty(c.cities()));
        m.put("budget_min", c.budgetMin() != null ? c.budgetMin().doubleValue() : null);
        m.put("budget_max", c.budgetMax() != null ? c.budgetMax().doubleValue() : null);
        m.put("surface_min", c.surfaceMin());
        m.put("surface_max", c.surfaceMax());
        m.put("furnished", c.furnished());
        m.put("equipments", nullToEmpty(c.equipments()));
        m.put("accepted_conditions", nullToEmpty(c.acceptedConditions()));
        m.put("rooms_min", c.roomsMin());
        m.put("bedrooms_min", c.bedroomsMin());
        m.put("pets_required", c.petsRequired());
        m.put("districts", nullToEmpty(c.districts()));
        m.put("center_lat", c.centerLat());
        m.put("center_lng", c.centerLng());
        m.put("max_distance_km", c.maxDistanceKm());
        return m;
    }

    public static Map<String, Object> toBien(Annonce a) {
        Map<String, Object> b = new HashMap<>();
        b.put("id", a.getId());
        b.put("title", a.getTitle());
        b.put("description", a.getDescription());
        b.put("category", a.getCategory());
        b.put("type", a.getType() != null ? a.getType().name() : null);
        b.put("city", a.getCity());
        b.put("price", a.getPrice() != null ? a.getPrice().doubleValue() : null);
        b.put("surface", a.getSurface());
        b.put("currency", a.getCurrency());
        b.put("fraud_statut", a.getFraudStatut());
        b.put("duplicate_statut", a.getDuplicateStatut());
        // Ce que l'agence a déclaré (colonnes) ; absent = non renseigné, jamais une valeur par
        // défaut.
        b.put("rooms", a.getRooms());
        b.put("bedrooms", a.getBedrooms());
        b.put("bathrooms", a.getBathrooms());
        b.put("declared_meuble", a.getFurnished());
        b.put("declared_etat", a.getPropertyCondition());
        b.put("declared_equipements", AnnonceFeature.brainLabels(a.getFeatures()));
        b.put("district", a.getDistrict());
        b.put("latitude", a.getLatitude());
        b.put("longitude", a.getLongitude());
        b.put("pets_allowed", petsAllowed(a));

        Map<String, Object> profile = visionProfile(a);
        if (profile != null) {
            b.put("vision_meuble", profile.get("meuble"));
            b.put("vision_etat", profile.get("etat_general"));
            b.put("vision_equipements", labels(profile.get("equipements"), "label"));
            b.put("vision_vues", asStringList(profile.get("vues")));
            b.put("vision_pieces", labels(profile.get("pieces"), "room_type"));
        }
        return b;
    }

    static Boolean petsAllowed(Annonce a) {
        Object v = a.getRulesJson() == null ? null : a.getRulesJson().get("petsAllowed");
        return v instanceof Boolean bool ? bool : null;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> visionProfile(Annonce a) {
        Map<String, Object> result = a.getAiVisionResult();
        if (result == null || !(result.get("profile") instanceof Map<?, ?> p)) {
            return null;
        }
        return (Map<String, Object>) p;
    }

    private static List<String> labels(Object list, String key) {
        List<String> out = new ArrayList<>();
        if (list instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m && m.get(key) != null) {
                    out.add(m.get(key).toString());
                }
            }
        }
        return out;
    }

    private static String firstPhoto(Annonce a) {
        if (a.getPhotos() == null) {
            return null;
        }
        return a.getPhotos().stream()
                .filter(u -> u != null && u.startsWith("https://"))
                .findFirst()
                .orElse(null);
    }

    private static List<String> nullToEmpty(List<String> l) {
        return l != null ? l : List.of();
    }

    private static List<String> asStringList(Object o) {
        if (!(o instanceof List<?> l)) {
            return List.of();
        }
        return l.stream().filter(x -> x != null).map(Object::toString).toList();
    }

    private static Long asLong(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }

    private static int asInt(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }
}
