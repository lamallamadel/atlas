package com.example.backend.owner;

import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.AnnonceMediaResponse;
import com.example.backend.dto.AnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.mandate.ContactMasker;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.service.AnnonceMediaService;
import com.example.backend.service.AnnoncePublicationService;
import com.example.backend.service.AnnonceService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Annonce publiée par le propriétaire lui-même (UC-P3), une par bien. Mêmes règles de publication
 * que les agences ; la première annonce d'un propriétaire, ou une annonce au score de fraude élevé,
 * attend la modération de la plateforme (R-PROP-04). L'adresse précise du bien n'est jamais
 * recopiée dans l'annonce : seul le quartier l'est (R-PROP-02).
 */
@Service
public class OwnerAnnonceService {

    public static final String PUBLISHER_OWNER = "OWNER";
    public static final String MOD_PENDING = "MOD_PENDING";
    public static final String MOD_APPROVED = "MOD_APPROVED";
    public static final String MOD_REJECTED = "MOD_REJECTED";

    private final OwnerPropertyService propertyService;
    private final AnnonceService annonceService;
    private final AnnonceRepository annonces;
    private final AnnonceMediaService mediaService;
    private final AnnoncePublicationService publicationService;
    private final int fraudThreshold;

    private final com.example.backend.repository.MandateRepository mandates;

    public OwnerAnnonceService(
            OwnerPropertyService propertyService,
            AnnonceService annonceService,
            AnnonceRepository annonces,
            AnnonceMediaService mediaService,
            AnnoncePublicationService publicationService,
            com.example.backend.repository.MandateRepository mandates,
            @Value("${atlas.owner.moderation.fraud-threshold:50}") int fraudThreshold) {
        this.mandates = mandates;
        this.propertyService = propertyService;
        this.annonceService = annonceService;
        this.annonces = annonces;
        this.mediaService = mediaService;
        this.publicationService = publicationService;
        this.fraudThreshold = fraudThreshold;
    }

    public record ListingRequest(String title, String description, BigDecimal price) {}

    static final String CONTACT_IN_TEXT = "CONTACT_IN_TEXT";
    private static final String CONTACT_MESSAGE =
            "Retirez le téléphone ou l'e-mail du titre et de la description : les visiteurs vous"
                    + " écrivent par Atlas";

    public record OwnerAnnonceView(
            Long id,
            Long propertyId,
            String title,
            String description,
            BigDecimal price,
            String currency,
            String status,
            String moderationStatus,
            String moderationNote,
            List<String> blockers,
            List<AnnonceMediaResponse> photos) {}

    @Transactional(readOnly = true)
    public OwnerAnnonceView view(Long propertyId) {
        PropertyEntity property = propertyService.get(propertyId);
        return annonces.findFirstByOrgIdAndPropertyId(property.getOrgId(), property.getId())
                .map(this::toView)
                .orElse(null);
    }

    /**
     * Crée ou met à jour l'annonce du bien (toujours en brouillon tant qu'elle n'est pas publiée).
     */
    @Transactional
    public OwnerAnnonceView save(Long propertyId, ListingRequest request) {
        PropertyEntity property = propertyService.get(propertyId);
        if (request.price() != null && request.price().signum() <= 0) {
            throw bad("PRICE_INVALID: le prix doit être supérieur à 0.");
        }
        Annonce annonce =
                annonces.findFirstByOrgIdAndPropertyId(property.getOrgId(), property.getId())
                        .orElse(null);
        if (annonce == null) {
            AnnonceCreateRequest create = new AnnonceCreateRequest();
            create.setTitle(text(request.title(), property.getTitle()));
            create.setDescription(text(request.description(), property.getDescription()));
            create.setPrice(
                    request.price() != null ? request.price() : property.getExpectedPrice());
            create.setCurrency("MAD");
            fillFromProperty(create, property);
            AnnonceResponse created = annonceService.create(create);
            annonce = annonces.findById(created.getId()).orElseThrow();
            annonce.setPropertyId(property.getId());
            annonce.setPublisherKind(PUBLISHER_OWNER);
        } else {
            annonce.setTitle(text(request.title(), annonce.getTitle()));
            annonce.setDescription(text(request.description(), annonce.getDescription()));
            if (request.price() != null) {
                annonce.setPrice(request.price());
            }
            copyProperty(annonce, property);
            // Une annonce refusée repart en brouillon modifiable ; la redemande repasse en
            // modération.
            if (MOD_REJECTED.equals(annonce.getModerationStatus())) {
                annonce.setModerationStatus(null);
            }
            annonce.setUpdatedAt(LocalDateTime.now());
            boolean onlineOrPending =
                    AnnonceStatus.normalize(annonce.getStatus()) == AnnonceStatus.PUBLISHED
                            || MOD_PENDING.equals(annonce.getModerationStatus());
            if (onlineOrPending && showsContact(annonce)) {
                throw bad(CONTACT_IN_TEXT + ": " + CONTACT_MESSAGE);
            }
        }
        return toView(annonces.save(annonce));
    }

    @Transactional
    public List<AnnonceMediaResponse> addPhotos(Long propertyId, List<MultipartFile> files) {
        Annonce annonce = require(propertyId);
        return mediaService.upload(annonce.getId(), files);
    }

    @Transactional
    public void deletePhoto(Long propertyId, Long mediaId) {
        Annonce annonce = require(propertyId);
        mediaService.delete(annonce.getId(), mediaId);
    }

    /**
     * Demande de publication : publiée tout de suite si le propriétaire a déjà une annonce validée
     * et que le score de fraude est bas, sinon mise en attente de modération.
     */
    @Transactional
    public OwnerAnnonceView requestPublication(Long propertyId) {
        Annonce annonce = require(propertyId);
        // R-PROP-05 : sous mandat exclusif, seule l'annonce de l'agence est en ligne.
        boolean exclusive =
                mandates
                        .findByPropertyIdAndStatusIn(
                                propertyId,
                                java.util.Set.of(
                                        com.example.backend.entity.MandateEntity
                                                .MANDATE_PENDING_SIGNATURE,
                                        com.example.backend.entity.MandateEntity.MANDATE_ACTIVE))
                        .stream()
                        .anyMatch(
                                m ->
                                        com.example.backend.entity.MandateEntity.EXCLUSIVE.equals(
                                                m.getMandateType()));
        if (exclusive) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "EXCLUSIVE_MANDATE: votre bien est confié en exclusivité à une agence ; c'est"
                            + " son annonce qui est en ligne.");
        }
        AnnonceStatus status = AnnonceStatus.normalize(annonce.getStatus());
        if (status == AnnonceStatus.PUBLISHED
                || MOD_PENDING.equals(annonce.getModerationStatus())) {
            return toView(annonce);
        }
        List<AnnoncePublicationService.Blocker> blockers = ownerBlockers(annonce);
        if (!blockers.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "PUBLICATION_BLOCKED: "
                            + String.join(
                                    " ; ",
                                    blockers.stream()
                                            .map(AnnoncePublicationService.Blocker::message)
                                            .toList()));
        }
        boolean trusted =
                annonces.existsByOrgIdAndModerationStatus(annonce.getOrgId(), MOD_APPROVED);
        boolean suspicious =
                (annonce.getFraudScore() != null && annonce.getFraudScore() >= fraudThreshold)
                        || publicationService.awaitsTrustReview(annonce);
        // Suspendue par Atlas : la confiance acquise ne suffit plus, la modération relit
        // (R-PLT-26).
        boolean held = annonce.getPlatformHeldAt() != null;
        if (trusted && !suspicious && !held) {
            annonceService.applyTransition(
                    annonce.getId(), AnnoncePublicationService.T_PUBLISH, null, null);
            annonce = annonces.findById(annonce.getId()).orElseThrow();
            annonce.setModerationStatus(MOD_APPROVED);
            annonce.setModeratedBy("auto");
            annonce.setModeratedAt(LocalDateTime.now());
        } else {
            annonce.setModerationStatus(MOD_PENDING);
            annonce.setModerationNote(null);
        }
        annonce.setUpdatedAt(LocalDateTime.now());
        return toView(annonces.save(annonce));
    }

    /** Retire l'annonce du portail (le propriétaire met en pause). */
    @Transactional
    public OwnerAnnonceView withdraw(Long propertyId) {
        Annonce annonce = require(propertyId);
        if (MOD_PENDING.equals(annonce.getModerationStatus())) {
            annonce.setModerationStatus(null);
            return toView(annonces.save(annonce));
        }
        annonceService.applyTransition(
                annonce.getId(),
                AnnoncePublicationService.T_SUSPEND,
                "OWNER_PAUSE",
                "Retirée par le propriétaire");
        return toView(annonces.findById(annonce.getId()).orElseThrow());
    }

    private Annonce require(Long propertyId) {
        PropertyEntity property = propertyService.get(propertyId);
        return annonces.findFirstByOrgIdAndPropertyId(property.getOrgId(), property.getId())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "NO_ANNONCE: rédigez d'abord l'annonce du bien."));
    }

    static AnnonceType typeOf(PropertyEntity property) {
        return "RENT".equals(property.getTransactionType()) ? AnnonceType.RENT : AnnonceType.SALE;
    }

    /** Ce que l'annonce reprend du bien (jamais l'adresse précise ni le titre foncier). */
    static void copyProperty(Annonce annonce, PropertyEntity property) {
        annonce.setType(typeOf(property));
        annonce.setCategory(property.getPropertyType());
        annonce.setCity(property.getCity());
        annonce.setAddress(property.getDistrict());
        annonce.setSurface(property.getSurface());
        annonce.setRooms(property.getRooms());
    }

    private static boolean showsContact(Annonce a) {
        return ContactMasker.inListing(a.getTitle()) || ContactMasker.inListing(a.getDescription());
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static void fillFromProperty(AnnonceCreateRequest create, PropertyEntity property) {
        create.setType(typeOf(property));
        create.setCategory(property.getPropertyType());
        create.setCity(property.getCity());
        create.setAddress(property.getDistrict());
        create.setSurface(property.getSurface());
        Map<String, Object> meta = new HashMap<>();
        if (property.getRooms() != null) {
            meta.put("rooms", property.getRooms());
        }
        create.setMeta(meta);
    }

    private OwnerAnnonceView toView(Annonce a) {
        List<String> blockers =
                AnnonceStatus.normalize(a.getStatus()) == AnnonceStatus.PUBLISHED
                        ? List.of()
                        : ownerBlockers(a).stream()
                                .map(AnnoncePublicationService.Blocker::message)
                                .toList();
        return new OwnerAnnonceView(
                a.getId(),
                a.getPropertyId(),
                a.getTitle(),
                a.getDescription(),
                a.getPrice(),
                a.getCurrency(),
                AnnonceStatus.normalize(a.getStatus()).name(),
                a.getModerationStatus(),
                a.getModerationNote(),
                blockers,
                mediaService.list(a.getId()));
    }

    /**
     * Ni le blocage d'Atlas ni un doublon ou une fraude présumés n'empêchent de demander : un
     * particulier n'a pas de manager, c'est la modération qui décide.
     */
    private List<AnnoncePublicationService.Blocker> ownerBlockers(Annonce annonce) {
        List<AnnoncePublicationService.Blocker> blockers =
                new ArrayList<>(
                        publicationService.publicationBlockers(annonce).stream()
                                .filter(
                                        b ->
                                                !AnnoncePublicationService.PLATFORM_HOLD.equals(
                                                                b.code())
                                                        && !AnnoncePublicationService.TRUST_BLOCKERS
                                                                .contains(b.code()))
                                .toList());
        if (showsContact(annonce)) {
            blockers.add(new AnnoncePublicationService.Blocker(CONTACT_IN_TEXT, CONTACT_MESSAGE));
        }
        return blockers;
    }

    private static String text(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
