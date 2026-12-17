package com.example.backend.listing;

import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.BrainVisionClient;
import com.example.backend.brain.ListingFacts;
import com.example.backend.brain.dto.DoublonResultDto;
import com.example.backend.brain.dto.DupliAnnonceDto;
import com.example.backend.brain.dto.FraudRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceMedia;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.listing.ListingAssistController.Checks;
import com.example.backend.listing.ListingAssistController.Draft;
import com.example.backend.listing.ListingAssistController.Duplicate;
import com.example.backend.listing.ListingAssistController.Fraud;
import com.example.backend.listing.ListingAssistController.Suggestion;
import com.example.backend.repository.AnnonceMediaRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.service.AnnonceService;
import com.example.backend.util.TenantContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Vérifie et rédige pendant la saisie, avec les mêmes règles qu'à l'enregistrement. */
@Service
public class ListingAssistService {

    /** Numéro provisoire de l'annonce en cours de saisie dans la comparaison. */
    private static final long DRAFT_ID = -1L;

    /** Le brain compare au plus 50 annonces : 49 de l'agence et celle en cours. */
    private static final int OTHERS = 49;

    private static final int MIN_TITLE = 5;

    private final BrainClientService brain;
    private final BrainVisionClient vision;
    private final AnnonceRepository annonces;
    private final AnnonceMediaRepository media;
    private final AnnonceService annonceService;

    public ListingAssistService(
            BrainClientService brain,
            BrainVisionClient vision,
            AnnonceRepository annonces,
            AnnonceMediaRepository media,
            AnnonceService annonceService) {
        this.brain = brain;
        this.vision = vision;
        this.annonces = annonces;
        this.media = media;
        this.annonceService = annonceService;
    }

    public Checks checks(Draft d) {
        return new Checks(fraud(d), duplicate(d));
    }

    private Fraud fraud(Draft d) {
        if (d.price() == null
                || d.price().compareTo(BigDecimal.ZERO) <= 0
                || d.surface() == null
                || d.surface() <= 0) {
            return null;
        }
        return brain.analyzeFraud(FraudRequest.of(facts(d)))
                .map(
                        r ->
                                new Fraud(
                                        r.getScoreFraude() != null ? r.getScoreFraude() : 0,
                                        r.getStatut(),
                                        r.getAlertes() != null ? r.getAlertes() : List.of(),
                                        Math.round(d.price().doubleValue() / d.surface())))
                .orElse(null);
    }

    private Duplicate duplicate(Draft d) {
        if (d.title() == null || d.title().trim().length() < MIN_TITLE) {
            return null;
        }
        List<Annonce> others =
                annonces
                        .findTop50ByOrgIdAndStatusNotOrderByCreatedAtDesc(
                                TenantContext.getOrgId(), AnnonceStatus.ARCHIVED)
                        .stream()
                        .filter(a -> !a.getId().equals(d.annonceId()))
                        .limit(OTHERS)
                        .toList();
        if (others.isEmpty()) {
            return new Duplicate(null, null, null, null);
        }
        List<DupliAnnonceDto> compared = new ArrayList<>();
        compared.add(new DupliAnnonceDto(DRAFT_ID, d.title().trim(), text(d.description())));
        others.forEach(
                a ->
                        compared.add(
                                new DupliAnnonceDto(
                                        a.getId(), a.getTitle(), text(a.getDescription()))));
        return brain.tryDetectDuplicates(compared)
                .map(
                        pairs ->
                                pairs.stream()
                                        .filter(p -> other(p) != null)
                                        .max(
                                                Comparator.comparingDouble(
                                                        DoublonResultDto::getSimilarite))
                                        .map(p -> view(p, others))
                                        .orElse(new Duplicate(null, null, null, null)))
                .orElse(null);
    }

    /** L'autre annonce de la paire, si la paire concerne celle en cours de saisie. */
    private static Long other(DoublonResultDto p) {
        if (Long.valueOf(DRAFT_ID).equals(p.getAnnonce1())) {
            return p.getAnnonce2();
        }
        return Long.valueOf(DRAFT_ID).equals(p.getAnnonce2()) ? p.getAnnonce1() : null;
    }

    private static Duplicate view(DoublonResultDto p, List<Annonce> others) {
        Long id = other(p);
        String title =
                others.stream()
                        .filter(a -> a.getId().equals(id))
                        .map(Annonce::getTitle)
                        .findFirst()
                        .orElse(null);
        return new Duplicate(id, title, p.getSimilarite(), p.getStatut());
    }

    public Suggestion description(Draft d) {
        BrainVisionClient.Result r =
                vision.describe(
                        facts(d).declared(),
                        analyses(d.annonceId()),
                        Boolean.TRUE.equals(d.brief()));
        Object text =
                r.outcome() == BrainVisionClient.Outcome.OK ? r.body().get("description") : null;
        if (text == null || text.toString().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_UNAVAILABLE: le texte n'a pas pu être proposé. Réessayez plus tard.");
        }
        return new Suggestion(text.toString(), !"template".equals(r.body().get("engine")));
    }

    /** Photos déjà lues d'une annonce enregistrée de l'agence. */
    private List<Map<String, Object>> analyses(Long annonceId) {
        if (annonceId == null) {
            return List.of();
        }
        annonceService.findEntityById(annonceId);
        return media.findByAnnonceIdOrderByPositionAscIdAsc(annonceId).stream()
                .filter(m -> AnnonceMedia.STATUS_DONE.equals(m.getAnalysisStatus()))
                .map(AnnonceMedia::getAnalysis)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private static ListingFacts facts(Draft d) {
        return new ListingFacts(
                d.title(),
                d.description(),
                d.category(),
                d.type(),
                d.city(),
                d.district(),
                d.surface(),
                d.price(),
                "MAD",
                d.rooms(),
                d.bedrooms(),
                d.bathrooms(),
                d.floor(),
                d.totalFloors(),
                d.yearBuilt(),
                d.landSurface(),
                d.furnished(),
                d.propertyCondition(),
                d.features());
    }

    private static String text(String s) {
        return s != null ? s : "";
    }
}
