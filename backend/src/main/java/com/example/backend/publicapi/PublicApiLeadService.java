package com.example.backend.publicapi;

import com.example.backend.billing.SubscriptionService;
import com.example.backend.dto.ConsentementCreateRequest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.DossierResponse;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ActivityVisibility;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.event.PortalLeadCreatedEvent;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.ConsentProof;
import com.example.backend.service.ConsentementService;
import com.example.backend.service.DossierService;
import com.example.backend.util.TenantContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Écritures de l'API publique (SF-20, lot 3.2) : création de lead (EX-API-007 à 009), note sur un
 * dossier (EX-API-010) et recherche par téléphone ou e-mail.
 *
 * <p>L'agence est toujours celle de la clé ; une agence en lecture seule (abonnement) n'écrit pas.
 * Un lead suit les règles d'attribution de l'agence et son accusé de réception, comme une demande
 * du portail ({@link PortalLeadCreatedEvent}).
 */
@Service
public class PublicApiLeadService {

    public static final String DEFAULT_SOURCE = "API";
    static final int MAX_TEXT = 5000;
    static final List<DossierStatus> CLOSED = List.of(DossierStatus.WON, DossierStatus.LOST);

    /** Lead reçu de l'appelant. Le consentement n'est enregistré qu'avec sa preuve (R-API-05). */
    public record LeadRequest(
            String name,
            String phone,
            String email,
            String source,
            Long annonceId,
            String message,
            Consent consent) {}

    /**
     * Accord du contact, tel qu'il l'a donné chez l'appelant : {@code text} est le texte qu'il a
     * vu, {@code grantedAt} sa date ; {@code marketing} ajoute la prospection au suivi de la
     * demande. {@code version} et {@code language} (fr, ar…), facultatifs, sont gardés avec la
     * preuve (SF-31, EX-QDD-030) ; sans eux, la version vaut « API » et la langue « fr ».
     */
    public record Consent(
            String text, String grantedAt, Boolean marketing, String version, String language) {}

    /** Réponse rendue à l'appelant, et rejouée pour la même clé d'idempotence. */
    public record Answer(int status, Map<String, Object> body) {}

    public record NoteRequest(String text) {}

    private final DossierService dossiers;
    private final DossierRepository dossierRepository;
    private final AnnonceRepository annonces;
    private final ActivityRepository activities;
    private final ConsentementService consents;
    private final SubscriptionService subscriptions;
    private final ApiIdempotencyRepository idempotency;
    private final ApplicationEventPublisher events;
    private final ObjectMapper objectMapper;

    public PublicApiLeadService(
            DossierService dossiers,
            DossierRepository dossierRepository,
            AnnonceRepository annonces,
            ActivityRepository activities,
            ConsentementService consents,
            SubscriptionService subscriptions,
            ApiIdempotencyRepository idempotency,
            ApplicationEventPublisher events,
            ObjectMapper objectMapper) {
        this.dossiers = dossiers;
        this.dossierRepository = dossierRepository;
        this.annonces = annonces;
        this.activities = activities;
        this.consents = consents;
        this.subscriptions = subscriptions;
        this.idempotency = idempotency;
        this.events = events;
        this.objectMapper = objectMapper;
    }

    /**
     * Crée le dossier « Nouveau » d'un lead, ou l'ajoute comme nouvelle demande au dossier ouvert
     * du même téléphone ou e-mail (200). Avec une clé d'idempotence, le même contenu renvoyé dans
     * les 24 heures reçoit la même réponse sans rien créer ; un autre contenu est refusé (409).
     */
    @Transactional
    public Answer createLead(
            String orgId, Long keyId, String keyName, LeadRequest request, String idemKey) {
        subscriptions.requireWritable(orgId);
        String key = idemKey == null || idemKey.isBlank() ? null : idemKey.trim();
        if (key == null) {
            return inOrg(orgId, () -> create(orgId, keyName, request, true));
        }
        if (key.length() > 255) {
            throw bad("IDEMPOTENCY_KEY_INVALID: 255 caractères au plus.");
        }
        String hash = hash(request);
        LocalDateTime now = LocalDateTime.now();
        Optional<ApiIdempotency> seen = idempotency.findByOrgIdAndIdempotencyKey(orgId, key);
        if (seen.isPresent()) {
            ApiIdempotency previous = seen.get();
            if (!previous.expired(now)) {
                if (!previous.getRequestHash().equals(hash)) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "IDEMPOTENCY_KEY_REUSED: cette clé d'idempotence a déjà servi pour un"
                                    + " autre lead dans les 24 dernières heures.");
                }
                return new Answer(previous.getResponseStatus(), previous.getResponseBody());
            }
            idempotency.delete(previous);
            idempotency.flush();
        }
        // Enregistrée avant la création : une seconde requête simultanée bute sur la clé unique.
        ApiIdempotency row =
                idempotency.saveAndFlush(new ApiIdempotency(orgId, keyId, key, hash, now));
        Answer answer = inOrg(orgId, () -> create(orgId, keyName, request, true));
        row.answer(answer.status(), answer.body());
        return answer;
    }

    /**
     * Lead saisi par un membre depuis son assistant (SF-29) : le dossier est à lui, donc ni routage
     * ni accusé de réception automatique au contact.
     */
    @Transactional
    public Answer createLeadByMember(String orgId, String assistant, LeadRequest request) {
        subscriptions.requireWritable(orgId);
        return inOrg(orgId, () -> create(orgId, assistant, request, false));
    }

    private Answer create(String orgId, String keyName, LeadRequest request, boolean announce) {
        String name = trimmed(request.name());
        String phone = trimmed(request.phone());
        String email = trimmed(request.email());
        if (name == null) {
            throw bad("NAME_REQUIRED: indiquez le nom du contact.");
        }
        if (phone == null && email == null) {
            throw bad("CONTACT_REQUIRED: indiquez un téléphone ou une adresse e-mail.");
        }
        if (name.length() > 255
                || (phone != null && phone.length() > 50)
                || (email != null && email.length() > 255)) {
            throw bad("FIELD_TOO_LONG: nom et e-mail 255 caractères au plus, téléphone 50.");
        }
        String message = trimmed(request.message());
        if (message != null && message.length() > MAX_TEXT) {
            throw bad("MESSAGE_TOO_LONG: " + MAX_TEXT + " caractères au plus.");
        }
        String source = Optional.ofNullable(trimmed(request.source())).orElse(DEFAULT_SOURCE);
        if (source.length() > 100) {
            throw bad("SOURCE_TOO_LONG: 100 caractères au plus.");
        }
        Consent consent = checkedConsent(request.consent());
        Annonce annonce =
                request.annonceId() == null ? null : ownAnnonce(orgId, request.annonceId());

        Optional<Dossier> open = openDossier(orgId, phone, email);
        if (open.isPresent()) {
            Dossier existing = open.get();
            note(
                    existing,
                    keyName,
                    (announce ? "Nouvelle demande reçue par l'API" : "Nouvelle demande saisie")
                            + " (source : "
                            + source
                            + ")"
                            + (message == null ? "" : "\n" + message),
                    Map.of("event", "LEAD_MERGED", "source", source));
            recordConsent(existing.getId(), phone, email, consent, keyName);
            return answer(200, existing.getId(), false);
        }

        DossierCreateRequest dossier = new DossierCreateRequest();
        dossier.setAnnonceId(annonce == null ? null : annonce.getId());
        dossier.setLeadName(name);
        dossier.setLeadPhone(phone);
        dossier.setLeadSource(source);
        dossier.setSource(DossierSource.WEB);
        dossier.setCaseType(annonce == null ? "CRM_LEAD" : caseTypeFor(annonce));
        dossier.setNotes(message);
        DossierResponse created = dossiers.create(dossier);
        Dossier saved = dossierRepository.findById(created.getId()).orElseThrow();
        if (email != null) {
            saved.setLeadEmail(email);
            dossierRepository.save(saved);
            dossiers.identityChanged(saved);
        }
        note(
                saved,
                keyName,
                (announce ? "Lead reçu par l'API" : "Lead saisi")
                        + " (source : "
                        + source
                        + ")"
                        + (message == null ? "" : "\n" + message),
                Map.of("event", "LEAD_CREATED", "source", source));
        recordConsent(saved.getId(), phone, email, consent, keyName);
        if (announce) {
            events.publishEvent(new PortalLeadCreatedEvent(saved.getId(), orgId));
        }
        return answer(201, saved.getId(), true);
    }

    /** Ajoute une note à l'historique d'un dossier de l'agence, signée du nom de la clé. */
    @Transactional
    public Map<String, Object> addNote(String orgId, String keyName, Long dossierId, String text) {
        subscriptions.requireWritable(orgId);
        String content = trimmed(text);
        if (content == null) {
            throw bad("TEXT_REQUIRED: la note est vide.");
        }
        if (content.length() > MAX_TEXT) {
            throw bad("TEXT_TOO_LONG: " + MAX_TEXT + " caractères au plus.");
        }
        return inOrg(
                orgId,
                () -> {
                    Dossier dossier =
                            dossierRepository
                                    .findById(dossierId)
                                    .filter(d -> orgId.equals(d.getOrgId()))
                                    .orElseThrow(
                                            () ->
                                                    new ResponseStatusException(
                                                            HttpStatus.NOT_FOUND,
                                                            "DOSSIER_NOT_FOUND: dossier introuvable"
                                                                    + " pour cette clé."));
                    ActivityEntity note = note(dossier, keyName, content, Map.of("event", "NOTE"));
                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("id", note.getId());
                    body.put("dossierId", dossier.getId());
                    body.put("author", author(keyName));
                    return body;
                });
    }

    /** Dossiers ouverts de l'agence pour ce téléphone ou cet e-mail, les plus récents d'abord. */
    @Transactional(readOnly = true)
    public List<DossierResponse> search(String orgId, String phone, String email) {
        String p = trimmed(phone);
        String e = trimmed(email);
        if (p == null && e == null) {
            throw bad("CONTACT_REQUIRED: indiquez phone ou email.");
        }
        return inOrg(
                orgId,
                () ->
                        openDossiers(orgId, p, e).stream()
                                .limit(20)
                                .map(d -> dossiers.getById(d.getId()))
                                .toList());
    }

    private Optional<Dossier> openDossier(String orgId, String phone, String email) {
        return openDossiers(orgId, phone, email).stream().findFirst();
    }

    private List<Dossier> openDossiers(String orgId, String phone, String email) {
        Map<Long, Dossier> found = new LinkedHashMap<>();
        if (phone != null) {
            dossierRepository
                    .findByLeadPhoneAndOrgIdAndStatusNotIn(phone, orgId, CLOSED)
                    .forEach(d -> found.put(d.getId(), d));
        }
        if (email != null) {
            dossierRepository
                    .findByLeadEmailAndOrgIdAndStatusNotIn(email, orgId, CLOSED)
                    .forEach(d -> found.put(d.getId(), d));
        }
        List<Dossier> list = new ArrayList<>(found.values());
        list.sort(
                Comparator.comparing(
                                Dossier::getCreatedAt,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .reversed());
        return list;
    }

    private ActivityEntity note(
            Dossier dossier, String keyName, String content, Map<String, Object> meta) {
        Map<String, Object> metadata = new HashMap<>(meta);
        metadata.put("via", "API");
        metadata.put("apiKey", keyName);
        ActivityEntity activity = new ActivityEntity();
        activity.setOrgId(dossier.getOrgId());
        activity.setType(ActivityType.NOTE);
        activity.setContent(content);
        activity.setDossier(dossier);
        activity.setVisibility(ActivityVisibility.INTERNAL);
        activity.setMetadata(metadata);
        activity.setCreatedBy(author(keyName));
        LocalDateTime now = LocalDateTime.now();
        activity.setCreatedAt(now);
        activity.setUpdatedAt(now);
        return activities.save(activity);
    }

    /** Signature d'une écriture de l'API dans l'historique : le nom de la clé. */
    public static String author(String keyName) {
        // Appel par jeton d'application (SF-28) : la signature est déjà faite (membre ou agence).
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                        instanceof
                        org.springframework.web.context.request.ServletRequestAttributes r
                && r.getRequest()
                                .getAttribute(
                                        com.example.backend.oauthapps.OAuthCaller.AUTHOR_ATTRIBUTE)
                        instanceof String signed) {
            return signed;
        }
        String name = keyName == null || keyName.isBlank() ? "sans nom" : keyName.trim();
        String author = "Clé d'API « " + name + " »";
        return author.length() > 255 ? author.substring(0, 255) : author;
    }

    private Consent checkedConsent(Consent consent) {
        if (consent == null) {
            return null;
        }
        if (trimmed(consent.text()) == null || trimmed(consent.grantedAt()) == null) {
            throw bad(
                    "CONSENT_PROOF_REQUIRED: un consentement doit porter le texte vu par le contact"
                            + " (text) et sa date (grantedAt).");
        }
        if (consent.text().length() > 2000) {
            throw bad("CONSENT_TEXT_TOO_LONG: 2000 caractères au plus.");
        }
        try {
            LocalDateTime when = parseDate(consent.grantedAt().trim());
            if (when.isAfter(LocalDateTime.now().plusMinutes(5))) {
                throw bad("CONSENT_DATE_INVALID: la date du consentement est dans le futur.");
            }
        } catch (DateTimeParseException e) {
            throw bad("CONSENT_DATE_INVALID: date ISO 8601 attendue (2026-12-22T10:30:00Z).");
        }
        return consent;
    }

    private static LocalDateTime parseDate(String value) {
        try {
            return java.time.OffsetDateTime.parse(value)
                    .atZoneSameInstant(java.time.ZoneId.systemDefault())
                    .toLocalDateTime();
        } catch (DateTimeParseException e) {
            return LocalDateTime.parse(value);
        }
    }

    /** Suivi de la demande (et prospection si demandée), sur les canaux donnés, avec la preuve. */
    private void recordConsent(
            Long dossierId, String phone, String email, Consent consent, String keyName) {
        if (consent == null) {
            return;
        }
        List<ConsentementChannel> channels = new ArrayList<>();
        if (phone != null) {
            channels.add(ConsentementChannel.PHONE);
            channels.add(ConsentementChannel.WHATSAPP);
        }
        if (email != null) {
            channels.add(ConsentementChannel.EMAIL);
        }
        List<ConsentementType> types = new ArrayList<>(List.of(ConsentementType.TRANSACTIONNEL));
        if (Boolean.TRUE.equals(consent.marketing())) {
            types.add(ConsentementType.MARKETING);
        }
        for (ConsentementType type : types) {
            for (ConsentementChannel channel : channels) {
                Map<String, Object> meta = new HashMap<>();
                meta.put("source", "API");
                meta.put("apiKey", keyName);
                ConsentProof.put(
                        meta,
                        consent.text().trim(),
                        trimmed(consent.version()) == null
                                ? ConsentProof.API_VERSION
                                : clip(consent.version().trim(), 60),
                        trimmed(consent.language()) == null
                                ? ConsentProof.FR
                                : clip(consent.language().trim().toLowerCase(Locale.ROOT), 10));
                meta.put("grantedAt", consent.grantedAt().trim());
                ConsentementCreateRequest c = new ConsentementCreateRequest();
                c.setDossierId(dossierId);
                c.setChannel(channel);
                c.setConsentType(type);
                c.setStatus(ConsentementStatus.GRANTED);
                c.setMeta(meta);
                consents.create(c);
            }
        }
    }

    private Annonce ownAnnonce(String orgId, Long id) {
        return annonces.findById(id)
                .filter(a -> orgId.equals(a.getOrgId()))
                .orElseThrow(
                        () -> bad("ANNONCE_NOT_FOUND: cette annonce n'est pas une de l'agence."));
    }

    private static String caseTypeFor(Annonce annonce) {
        return annonce.getType() == null
                ? "CRM_LEAD"
                : switch (annonce.getType()) {
                    case SALE -> "CRM_LEAD_BUY";
                    case RENT, RENTAL, LEASE -> "CRM_LEAD_RENT";
                    default -> "CRM_LEAD";
                };
    }

    private static Answer answer(int status, Long dossierId, boolean created) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dossierId", dossierId);
        body.put("created", created);
        return new Answer(status, body);
    }

    private String hash(LeadRequest request) {
        try {
            byte[] json = objectMapper.writeValueAsBytes(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json));
        } catch (NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T inOrg(String orgId, Supplier<T> work) {
        String previous = TenantContext.getOrgId();
        TenantContext.setOrgId(orgId);
        try {
            return work.get();
        } finally {
            if (previous != null) {
                TenantContext.setOrgId(previous);
            } else {
                TenantContext.clear();
            }
        }
    }

    private static String trimmed(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static String clip(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
