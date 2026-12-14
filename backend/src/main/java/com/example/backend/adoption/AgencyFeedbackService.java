package com.example.backend.adoption;

import com.example.backend.billing.SubscriptionService;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Avis des agences (vague 3 du plan « 5 CRM », action 15). Après 30 jours, l'administrateur de
 * l'agence est invité à noter Atlas Immobilier ; il peut remettre à plus tard (redemandé 30 jours
 * après). Rien n'est publié : l'accord de publication est explicite, décoché par défaut, et le
 * texte accepté est gardé avec l'heure. La plateforme voit les avis pour décider, à la main, d'une
 * éventuelle publication.
 */
@Service
public class AgencyFeedbackService {

    public static final int DAYS_BEFORE_ASKING = 30;
    public static final int DAYS_BEFORE_ASKING_AGAIN = 30;
    public static final int MAX_COMMENT = 1000;
    public static final String CONSENT_TEXT =
            "J'accepte qu'Atlas Immobilier publie cet avis, avec le nom de mon agence, sur son site"
                    + " et ses documents commerciaux.";

    public record ReviewView(
            String status,
            Integer rating,
            String comment,
            boolean publicationConsent,
            LocalDateTime answeredAt) {}

    /** {@code due} : l'agence peut être invitée à donner son avis maintenant. */
    public record Prompt(boolean due, String consentText, ReviewView review) {}

    public record SubmitRequest(Integer rating, String comment, Boolean publicationConsent) {}

    public record PlatformReview(
            String orgId,
            String agencyName,
            Integer rating,
            String comment,
            boolean publicationConsent,
            String consentText,
            LocalDateTime consentAt,
            LocalDateTime answeredAt) {}

    private final AgencyFeedbackRepository reviews;
    private final OrganizationRepository organizations;
    private final SubscriptionService subscriptions;

    public AgencyFeedbackService(
            AgencyFeedbackRepository reviews,
            OrganizationRepository organizations,
            SubscriptionService subscriptions) {
        this.reviews = reviews;
        this.organizations = organizations;
        this.subscriptions = subscriptions;
    }

    @Transactional(readOnly = true)
    public Prompt prompt(String orgId) {
        Optional<AgencyFeedbackEntity> existing = reviews.findByOrgId(orgId);
        ReviewView view = existing.map(AgencyFeedbackService::view).orElse(null);
        return new Prompt(isDue(orgId, existing.orElse(null)), CONSENT_TEXT, view);
    }

    @Transactional
    public ReviewView submit(String orgId, String userId, SubmitRequest request) {
        if (request == null
                || request.rating() == null
                || request.rating() < 1
                || request.rating() > 5) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "La note va de 1 à 5 étoiles.");
        }
        String comment = request.comment() == null ? null : request.comment().strip();
        if (comment != null && comment.isEmpty()) {
            comment = null;
        }
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Le commentaire dépasse " + MAX_COMMENT + " caractères.");
        }
        subscriptions.requireWritable(orgId);
        boolean consent = Boolean.TRUE.equals(request.publicationConsent());
        LocalDateTime now = LocalDateTime.now();
        AgencyFeedbackEntity r = reviews.findByOrgId(orgId).orElseGet(() -> create(orgId));
        r.setUserId(userId);
        r.setStatus(AgencyFeedbackEntity.ANSWERED);
        r.setRating(request.rating());
        r.setComment(comment);
        r.setPublicationConsent(consent);
        r.setConsentText(consent ? CONSENT_TEXT : null);
        r.setConsentAt(consent ? now : null);
        r.setDismissedUntil(null);
        r.setAnsweredAt(now);
        return view(reviews.save(r));
    }

    /** « Plus tard » : redemandé dans 30 jours ; sans effet sur un avis déjà donné. */
    @Transactional
    public Prompt dismiss(String orgId, String userId) {
        subscriptions.requireWritable(orgId);
        AgencyFeedbackEntity r = reviews.findByOrgId(orgId).orElseGet(() -> create(orgId));
        if (!AgencyFeedbackEntity.ANSWERED.equals(r.getStatus())) {
            r.setUserId(userId);
            r.setStatus(AgencyFeedbackEntity.DISMISSED);
            r.setDismissedUntil(LocalDateTime.now().plusDays(DAYS_BEFORE_ASKING_AGAIN));
            r = reviews.save(r);
        }
        return new Prompt(false, CONSENT_TEXT, view(r));
    }

    /** Avis donnés, les plus récents d'abord, avec le nom de l'agence (plateforme). */
    @Transactional(readOnly = true)
    public List<PlatformReview> platformReviews() {
        List<AgencyFeedbackEntity> answered =
                reviews.findByStatusOrderByAnsweredAtDesc(AgencyFeedbackEntity.ANSWERED);
        Map<String, String> names = new HashMap<>();
        organizations
                .findByOrgIdIn(answered.stream().map(AgencyFeedbackEntity::getOrgId).toList())
                .forEach(o -> names.put(o.getOrgId(), o.getDisplayName()));
        return answered.stream()
                .map(
                        r ->
                                new PlatformReview(
                                        r.getOrgId(),
                                        names.getOrDefault(r.getOrgId(), r.getOrgId()),
                                        r.getRating(),
                                        r.getComment(),
                                        r.isPublicationConsent(),
                                        r.getConsentText(),
                                        r.getConsentAt(),
                                        r.getAnsweredAt()))
                .toList();
    }

    private boolean isDue(String orgId, AgencyFeedbackEntity existing) {
        LocalDateTime now = LocalDateTime.now();
        if (existing != null) {
            if (AgencyFeedbackEntity.ANSWERED.equals(existing.getStatus())) {
                return false;
            }
            if (existing.getDismissedUntil() != null && existing.getDismissedUntil().isAfter(now)) {
                return false;
            }
        }
        Optional<OrganizationEntity> org = organizations.findByOrgId(orgId);
        if (org.isEmpty()
                || org.get().isOwner()
                || OrganizationEntity.TYPE_PLATFORM.equals(org.get().getOrgType())
                || org.get().getCreatedAt() == null) {
            return false;
        }
        if (!subscriptions.access(orgId).canWrite()) {
            return false;
        }
        return !org.get().getCreatedAt().isAfter(now.minusDays(DAYS_BEFORE_ASKING));
    }

    private static AgencyFeedbackEntity create(String orgId) {
        AgencyFeedbackEntity r = new AgencyFeedbackEntity();
        r.setOrgId(orgId);
        return r;
    }

    private static ReviewView view(AgencyFeedbackEntity r) {
        return new ReviewView(
                r.getStatus(),
                r.getRating(),
                r.getComment(),
                r.isPublicationConsent(),
                r.getAnsweredAt());
    }
}
