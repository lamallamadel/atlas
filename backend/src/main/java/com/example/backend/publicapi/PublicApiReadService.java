package com.example.backend.publicapi;

import com.example.backend.entity.Annonce;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.service.AnnonceMediaService;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Lectures de l'API publique (SF-20, lot 3.3, EX-API-011) : annonces publiées et rendez-vous de
 * l'agence de la clé, paginés et triés du plus ancien changement au plus récent, pour qu'un outil
 * reprenne là où il s'est arrêté avec {@code updatedSince}.
 */
@Service
public class PublicApiReadService {

    static final int MAX_SIZE = 100;
    static final int DEFAULT_SIZE = 20;
    private static final Sort BY_CHANGE = Sort.by("updatedAt").ascending().and(Sort.by("id"));

    /** Une page de résultats, sans le format interne de Spring. */
    public record PageView<T>(
            List<T> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasNext) {
        static <T> PageView<T> of(Page<?> page, List<T> content) {
            return new PageView<>(
                    content,
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages(),
                    page.hasNext());
        }
    }

    /**
     * Annonce publiée, telle qu'un outil tiers la lit. Le point précis sur la carte n'en sort pas :
     * il reste dans l'agence, comme sur le portail.
     */
    public record ListingView(
            Long id,
            String title,
            String description,
            String type,
            String category,
            BigDecimal price,
            String currency,
            String city,
            String district,
            Double surface,
            Integer rooms,
            Integer bedrooms,
            Integer bathrooms,
            Boolean furnished,
            List<String> features,
            List<String> photos,
            String videoUrl,
            String virtualTourUrl,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {}

    /** Rendez-vous de l'agence, avec son dossier. */
    public record AppointmentView(
            Long id,
            Long dossierId,
            Long annonceId,
            String status,
            LocalDateTime startTime,
            LocalDateTime endTime,
            String location,
            String assignedTo,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {}

    private final AnnonceRepository annonces;
    private final AppointmentRepository appointments;
    private final AnnonceMediaService media;
    private final String publicBaseUrl;

    public PublicApiReadService(
            AnnonceRepository annonces,
            AppointmentRepository appointments,
            AnnonceMediaService media,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.annonces = annonces;
        this.appointments = appointments;
        this.media = media;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Annonces publiées de l'agence (hors annonces suspendues par l'équipe Atlas). */
    @Transactional(readOnly = true)
    public PageView<ListingView> listings(
            String orgId, String updatedSince, Integer page, Integer size) {
        LocalDateTime since = since(updatedSince);
        Specification<Annonce> spec =
                (root, query, cb) -> {
                    List<Predicate> p = new ArrayList<>();
                    p.add(cb.equal(root.get("orgId"), orgId));
                    p.add(cb.equal(root.get("status"), AnnonceStatus.PUBLISHED));
                    p.add(cb.isNull(root.get("platformHeldAt")));
                    if (since != null) {
                        p.add(cb.greaterThanOrEqualTo(root.get("updatedAt"), since));
                    }
                    return cb.and(p.toArray(Predicate[]::new));
                };
        Page<Annonce> found = annonces.findAll(spec, pageRequest(page, size));
        Map<Long, List<Long>> uploaded =
                media.uploadedPhotoIds(found.getContent().stream().map(Annonce::getId).toList());
        return PageView.of(
                found, found.getContent().stream().map(a -> listing(a, uploaded)).toList());
    }

    /** Rendez-vous de l'agence, au choix d'un statut. */
    @Transactional(readOnly = true)
    public PageView<AppointmentView> appointments(
            String orgId, String updatedSince, String status, Integer page, Integer size) {
        LocalDateTime since = since(updatedSince);
        AppointmentStatus wanted = status(status);
        Specification<AppointmentEntity> spec =
                (root, query, cb) -> {
                    List<Predicate> p = new ArrayList<>();
                    p.add(cb.equal(root.get("orgId"), orgId));
                    if (since != null) {
                        p.add(cb.greaterThanOrEqualTo(root.get("updatedAt"), since));
                    }
                    if (wanted != null) {
                        p.add(cb.equal(root.get("status"), wanted));
                    }
                    return cb.and(p.toArray(Predicate[]::new));
                };
        Page<AppointmentEntity> found = appointments.findAll(spec, pageRequest(page, size));
        return PageView.of(found, found.getContent().stream().map(this::appointment).toList());
    }

    private ListingView listing(Annonce a, Map<Long, List<Long>> uploaded) {
        List<String> photos = new ArrayList<>();
        if (a.getPhotos() != null) {
            a.getPhotos().stream().filter(x -> x != null && !x.isBlank()).forEach(photos::add);
        }
        for (Long mediaId : uploaded.getOrDefault(a.getId(), List.of())) {
            photos.add(
                    publicBaseUrl + "/api/v1/portal/annonces/" + a.getId() + "/media/" + mediaId);
        }
        return new ListingView(
                a.getId(),
                a.getTitle(),
                a.getDescription(),
                a.getType() == null ? null : a.getType().name(),
                a.getCategory(),
                a.getPrice(),
                a.getCurrency(),
                a.getCity(),
                a.getDistrict(),
                a.getSurface(),
                a.getRooms(),
                a.getBedrooms(),
                a.getBathrooms(),
                a.getFurnished(),
                a.getFeatures() == null ? List.of() : List.copyOf(a.getFeatures()),
                photos,
                a.getVideoUrl(),
                a.getVirtualTourUrl(),
                a.getCreatedAt(),
                a.getUpdatedAt());
    }

    private AppointmentView appointment(AppointmentEntity a) {
        return new AppointmentView(
                a.getId(),
                a.getDossier() == null ? null : a.getDossier().getId(),
                a.getDossier() == null ? null : a.getDossier().getAnnonceId(),
                a.getStatus() == null ? null : a.getStatus().name(),
                a.getStartTime(),
                a.getEndTime(),
                a.getLocation(),
                a.getAssignedTo(),
                a.getCreatedAt(),
                a.getUpdatedAt());
    }

    private static PageRequest pageRequest(Integer page, Integer size) {
        int p = page == null ? 0 : page;
        int s = size == null ? DEFAULT_SIZE : size;
        if (p < 0 || s < 1 || s > MAX_SIZE) {
            throw bad("PAGE_INVALID: page ≥ 0 et size entre 1 et " + MAX_SIZE + ".");
        }
        return PageRequest.of(p, s, BY_CHANGE);
    }

    /** Date ISO 8601, avec ou sans fuseau (sans fuseau : heure du serveur). */
    static LocalDateTime since(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        try {
            return OffsetDateTime.parse(v)
                    .atZoneSameInstant(ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException e) {
            try {
                return LocalDateTime.parse(v);
            } catch (DateTimeParseException again) {
                throw bad("UPDATED_SINCE_INVALID: date ISO 8601 attendue (2026-12-22T10:30:00Z).");
            }
        }
    }

    private static AppointmentStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return AppointmentStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw bad("STATUS_INVALID: SCHEDULED, CONFIRMED, COMPLETED, CANCELLED ou RESCHEDULED.");
        }
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
