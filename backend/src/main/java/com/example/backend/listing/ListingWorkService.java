package com.example.backend.listing;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AnnonceMedia;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.listing.ListingWorkController.Activity;
import com.example.backend.listing.ListingWorkController.Mandate;
import com.example.backend.listing.ListingWorkController.Request;
import com.example.backend.listing.ListingWorkController.Visit;
import com.example.backend.listing.ListingWorkController.Work;
import com.example.backend.mandate.MandateLifecycleService;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceMediaRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.AnnonceMediaService;
import com.example.backend.service.AnnonceQualityService;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.PublicLeadService;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Chiffres d'une page de la liste en quelques requêtes, et activité d'une annonce. Les requêtes
 * portent l'agence ; le filtre « Mes dossiers » s'applique aux dossiers, acheteurs et rendez-vous
 * lus.
 *
 * <p>Sans transaction englobante : un mandat confié à un collègue répond 404, ce qui ne doit pas
 * annuler le reste de la lecture.
 */
@Service
public class ListingWorkService {

    private static final int MAX_IDS = 50;
    private static final int MAX_REQUESTS = 5;
    private static final String DISMISSED = "DISMISSED";
    private static final String NOT_INTERESTED = "PAS_INTERESSE";
    private static final Set<AppointmentStatus> PLANNED = AppointmentStatus.PLANNED;

    private final AnnonceRepository annonces;
    private final AnnonceDossierMatchRepository matches;
    private final ListingVisitRepository visits;
    private final DossierRepository dossiers;
    private final AnnonceQualityService quality;
    private final AnnonceService annonceService;
    private final MandateLifecycleService mandates;
    private final AnnonceMediaRepository media;
    private final PriceHints priceHints;
    private final AgendaAccess access;

    public ListingWorkService(
            AnnonceRepository annonces,
            AnnonceDossierMatchRepository matches,
            ListingVisitRepository visits,
            DossierRepository dossiers,
            AnnonceQualityService quality,
            AnnonceService annonceService,
            MandateLifecycleService mandates,
            AnnonceMediaRepository media,
            PriceHints priceHints,
            AgendaAccess access) {
        this.annonces = annonces;
        this.matches = matches;
        this.visits = visits;
        this.dossiers = dossiers;
        this.quality = quality;
        this.annonceService = annonceService;
        this.mandates = mandates;
        this.media = media;
        this.priceHints = priceHints;
        this.access = access;
    }

    public List<Work> work(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > MAX_IDS) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "TOO_MANY_IDS: 50 annonces au plus.");
        }
        String org = TenantContext.getOrgId();
        List<Annonce> page =
                annonces.findAllById(ids).stream().filter(a -> org.equals(a.getOrgId())).toList();
        List<Long> own = page.stream().map(Annonce::getId).toList();
        if (own.isEmpty()) {
            return List.of();
        }
        Map<Long, List<AnnonceDossierMatch>> buyers = new HashMap<>();
        for (AnnonceDossierMatch m : matches.findByOrgIdAndAnnonceIdIn(org, own)) {
            if (!DISMISSED.equals(m.getStatus())) {
                buyers.computeIfAbsent(m.getAnnonceId(), k -> new ArrayList<>()).add(m);
            }
        }
        Map<Long, LocalDateTime> next = new HashMap<>();
        visits.upcoming(org, own, PLANNED, LocalDateTime.now())
                .forEach(v -> next.merge(v.annonceId(), v.startTime(), ListingWorkService::first));
        List<Long> withoutLink =
                page.stream()
                        .filter(a -> a.getPhotos() == null || a.getPhotos().isEmpty())
                        .map(Annonce::getId)
                        .toList();
        Map<Long, String> photos = new HashMap<>();
        if (!withoutLink.isEmpty()) {
            media.findByAnnonceIdInAndSourceOrderByPositionAscIdAsc(
                            withoutLink, AnnonceMedia.SOURCE_UPLOAD)
                    .forEach(
                            m ->
                                    photos.putIfAbsent(
                                            m.getAnnonceId(),
                                            AnnonceMediaService.toResponse(m).url()));
        }
        return page.stream()
                .map(
                        a -> {
                            List<AnnonceDossierMatch> b = buyers.getOrDefault(a.getId(), List.of());
                            return new Work(
                                    a.getId(),
                                    b.size(),
                                    (int) b.stream().filter(ListingWorkService::toNotify).count(),
                                    (int) b.stream().filter(ListingWorkService::toAnswer).count(),
                                    next.get(a.getId()),
                                    missing(a),
                                    photos.get(a.getId()));
                        })
                .toList();
    }

    private static LocalDateTime first(LocalDateTime a, LocalDateTime b) {
        return a.isBefore(b) ? a : b;
    }

    private static boolean toNotify(AnnonceDossierMatch m) {
        return m.getPitchedAt() == null
                && m.getReplyIntent() == null
                && m.getVisitAppointmentId() == null;
    }

    private static boolean toAnswer(AnnonceDossierMatch m) {
        return m.getReplyIntent() != null
                && !NOT_INTERESTED.equals(m.getReplyIntent())
                && m.getVisitAppointmentId() == null
                && m.getFollowUpDoneAt() == null;
    }

    private String missing(Annonce a) {
        if (a.getStatus() != AnnonceStatus.DRAFT && a.getStatus() != AnnonceStatus.SUSPENDED) {
            return null;
        }
        return quality.evaluate(a).blockingMissing().stream()
                .findFirst()
                .map(AnnonceQualityService.Criterion::label)
                .orElse(null);
    }

    public Activity activity(Long id) {
        Annonce a = annonceService.findEntityById(id);
        String org = a.getOrgId();
        List<Visit> planned =
                visits.upcoming(org, List.of(id), PLANNED, LocalDateTime.now()).stream()
                        .sorted(Comparator.comparing(ListingVisitRepository.Row::startTime))
                        .map(
                                v ->
                                        // Visite d'un collègue : l'heure compte pour le bien, le
                                        // client ne regarde que lui.
                                        access.canManage(v.owner())
                                                ? new Visit(
                                                        v.appointmentId(),
                                                        v.dossierId(),
                                                        v.clientName(),
                                                        v.startTime(),
                                                        v.location())
                                                : new Visit(
                                                        null, null, null, v.startTime(), null))
                        .distinct()
                        .toList();
        List<Request> requests =
                dossiers
                        .findByOrgIdAndAnnonceIdAndLeadSourceOrderByCreatedAtDesc(
                                org,
                                id,
                                PublicLeadService.SOURCE_PORTAIL,
                                PageRequest.of(0, MAX_REQUESTS))
                        .stream()
                        .map(
                                (Dossier d) ->
                                        new Request(
                                                d.getId(),
                                                d.getLeadName(),
                                                d.getNotes(),
                                                d.getCreatedAt()))
                        .toList();
        return new Activity(
                planned, requests, mandate(a.getMandateId()), priceHints.of(a));
    }

    /** Mandat reçu par la bourse ; vide s'il n'y en a pas ou s'il est confié à un collègue. */
    private Mandate mandate(Long mandateId) {
        if (mandateId == null) {
            return null;
        }
        try {
            var m = mandates.agencyMandate(mandateId);
            return new Mandate(
                    m.id(),
                    m.owner() != null ? m.owner().name() : null,
                    m.mandateType(),
                    m.status(),
                    m.endsAt(),
                    m.commissionKind(),
                    m.commissionValue(),
                    m.commissionPayer());
        } catch (ResponseStatusException e) {
            return null;
        }
    }
}
