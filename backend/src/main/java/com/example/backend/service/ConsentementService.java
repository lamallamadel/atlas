package com.example.backend.service;

import com.example.backend.dto.ConsentementCreateRequest;
import com.example.backend.dto.ConsentementMapper;
import com.example.backend.dto.ConsentementResponse;
import com.example.backend.dto.ConsentementUpdateRequest;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConsentementService {

    private static final Logger logger = LoggerFactory.getLogger(ConsentementService.class);

    private static final DateTimeFormatter DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ConsentementRepository consentementRepository;
    private final DossierRepository dossierRepository;
    private final ConsentementMapper consentementMapper;
    private final ActivityService activityService;
    private final OutboundMessageService outboundMessageService;
    private final ConsentEventService consentEventService;

    public ConsentementService(
            ConsentementRepository consentementRepository,
            DossierRepository dossierRepository,
            ConsentementMapper consentementMapper,
            ActivityService activityService,
            OutboundMessageService outboundMessageService,
            ConsentEventService consentEventService) {
        this.consentementRepository = consentementRepository;
        this.dossierRepository = dossierRepository;
        this.consentementMapper = consentementMapper;
        this.activityService = activityService;
        this.outboundMessageService = outboundMessageService;
        this.consentEventService = consentEventService;
    }

    /** Auteur gardé quand personne n'est connecté : le visiteur du portail, ou un lien. */
    static final String VISITOR = "VISITEUR";

    /** Accord recueilli par l'agent (oral, en agence, écrit...). */
    public static final String SOURCE_AGENT = "AGENT";

    /** Accord confirmé par le client lui-même via le lien de confirmation. */
    public static final String SOURCE_CLIENT_LINK = "CLIENT_LINK";

    private static final java.util.Set<String> CLIENT_PROOF_KEYS =
            java.util.Set.of("optInTimestamp", "ipAddress", "doubleOptInConfirmed", "userAgent");

    /**
     * Saisie par l'agent : la preuve (qui, quand) est posée par le serveur, et les champs qui
     * attestent une confirmation par le client (IP, double opt-in) sont retirés — seule la page de
     * confirmation peut les renseigner.
     */
    public static void stampAgentProof(Map<String, Object> meta, LocalDateTime now) {
        CLIENT_PROOF_KEYS.forEach(meta::remove);
        String user = currentUser();
        meta.put("recordedBy", user != null ? user : "inconnu");
        // Nom lisible de l'auteur, pour la preuve affichée sur la fiche (SF-31, EX-QDD-033).
        org.springframework.security.core.Authentication current =
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication();
        if (current != null
                && current.getPrincipal()
                        instanceof org.springframework.security.oauth2.jwt.Jwt jwt) {
            String name = jwt.getClaimAsString("name");
            if (name == null || name.isBlank()) {
                name = jwt.getClaimAsString("preferred_username");
            }
            if (name != null && !name.isBlank()) {
                meta.put("recordedByName", name.length() > 120 ? name.substring(0, 120) : name);
            }
        }
        meta.put("recordedAt", now.toString());
        Object method = meta.get("method");
        if (method == null || String.valueOf(method).isBlank()) {
            meta.put("method", "NON_PRECISE");
        }
    }

    private static String currentUser() {
        String user = TenantContext.getUserId();
        if (user != null) {
            return user;
        }
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext()
                        .getAuthentication();
        return auth != null ? auth.getName() : null;
    }

    /** Qui a changé cet accord : le membre, la clé ou l'application d'API, sinon le visiteur. */
    private static String changedBy() {
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes r) {
            Object key = r.getRequest().getAttribute("apiKeyName");
            if (key != null) {
                return com.example.backend.publicapi.PublicApiLeadService.author(key.toString());
            }
        }
        String user = currentUser();
        return user == null || user.isBlank() || "anonymousUser".equals(user) ? VISITOR : user;
    }

    private com.example.backend.deals.DealConversionService deals;

    /** Personnes et affaires de l'ADR 0015 ; absent des tests unitaires. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDeals(com.example.backend.deals.DealConversionService deals) {
        this.deals = deals;
    }

    /**
     * Accord noté par un membre de l'agence : toujours recueilli par lui (R-QDD-09). La preuve d'un
     * accord donné par le client ne vient que de sa page de confirmation, de son espace ou du
     * portail, jamais de ce que le membre envoie.
     */
    @Transactional
    public ConsentementResponse createByMember(ConsentementCreateRequest request) {
        Map<String, Object> meta =
                request.getMeta() == null ? new HashMap<>() : new HashMap<>(request.getMeta());
        ConsentProof.FROZEN_KEYS.forEach(meta::remove);
        meta.put("source", SOURCE_AGENT);
        request.setMeta(meta);
        return create(request);
    }

    /**
     * Correction par un membre : la preuve ne se réécrit pas, et celle du client ne couvre ni un
     * autre canal ni un accord redonné par l'agent.
     */
    @Transactional
    public ConsentementResponse updateByMember(Long id, ConsentementUpdateRequest request) {
        if (request.getMeta() != null) {
            Map<String, Object> meta = new HashMap<>(request.getMeta());
            ConsentProof.FROZEN_KEYS.forEach(meta::remove);
            request.setMeta(meta);
        }
        consentementRepository
                .findById(id)
                .filter(c -> c.getOrgId().equals(TenantContext.getOrgId()))
                .filter(
                        c ->
                                c.getChannel() != request.getChannel()
                                        || (request.getStatus() == ConsentementStatus.GRANTED
                                                && c.getStatus() != ConsentementStatus.GRANTED))
                .ifPresent(
                        c -> {
                            Map<String, Object> proof =
                                    c.getMeta() == null
                                            ? new HashMap<>()
                                            : new HashMap<>(c.getMeta());
                            proof.put("source", SOURCE_AGENT);
                            stampAgentProof(proof, LocalDateTime.now());
                            ConsentProof.put(
                                    proof,
                                    ConsentProof.agentNote(
                                            request.getChannel(),
                                            c.getConsentType(),
                                            request.getStatus(),
                                            proof.get("method")),
                                    ConsentProof.AGENT_NOTE_VERSION,
                                    ConsentProof.FR);
                            c.setMeta(proof);
                        });
        return update(id, request);
    }

    @Transactional
    public ConsentementResponse create(ConsentementCreateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        if (request.getDossierId() == null && request.getContactId() == null) {
            throw new IllegalArgumentException("Dossier ID or contact ID is required");
        }
        ConsentementEntity consentement = consentementMapper.toEntity(request);
        consentement.setOrgId(orgId);
        if (request.getDossierId() == null) {
            // Noté sur la fiche de la personne : seul un membre de l'agence peut l'avoir recueilli.
            consentement.setContactId(requireContact(request.getContactId()).getId());
            Map<String, Object> proof =
                    request.getMeta() == null ? new HashMap<>() : new HashMap<>(request.getMeta());
            proof.put("source", SOURCE_AGENT);
            consentement.setMeta(proof);
        } else {
            Dossier dossier =
                    dossierRepository
                            .findById(request.getDossierId())
                            .filter(d -> orgId.equals(d.getOrgId()))
                            .orElseThrow(
                                    () ->
                                            new EntityNotFoundException(
                                                    "Dossier not found with id: "
                                                            + request.getDossierId()));
            consentement.setDossier(dossier);
            if (deals != null) {
                deals.stampConsent(dossier, consentement);
            }
        }

        LocalDateTime now = LocalDateTime.now();
        consentement.setCreatedAt(now);
        consentement.setUpdatedAt(now);

        Map<String, Object> meta =
                consentement.getMeta() != null
                        ? new HashMap<>(consentement.getMeta())
                        : new HashMap<>();
        meta.put("previousStatus", null);
        meta.put("changedBy", changedBy());
        meta.put("changedAt", now.toString());
        if (SOURCE_AGENT.equals(meta.get("source"))) {
            stampAgentProof(meta, now);
        }
        if (SOURCE_AGENT.equals(meta.get("source"))
                || (meta.get("source") == null && meta.get(ConsentProof.TEXT) == null)) {
            // Ce que l'agent a déclaré, en français, posé par le serveur (SF-31, EX-QDD-030).
            ConsentProof.put(
                    meta,
                    ConsentProof.agentNote(
                            consentement.getChannel(),
                            consentement.getConsentType(),
                            consentement.getStatus(),
                            meta.get("method")),
                    ConsentProof.AGENT_NOTE_VERSION,
                    ConsentProof.FR);
        }
        consentement.setMeta(meta);

        ConsentementEntity saved = consentementRepository.save(consentement);

        if (saved.getStatus() == ConsentementStatus.GRANTED) {
            logConsentGrantedActivity(saved);
            consentEventService.emitEvent(saved, "GRANTED", null, null);
        } else if (saved.getStatus() == ConsentementStatus.DENIED) {
            consentEventService.emitEvent(saved, "DENIED", null, null);
        } else if (saved.getStatus() == ConsentementStatus.PENDING) {
            consentEventService.emitEvent(saved, "PENDING", null, null);
        }

        return consentementMapper.toResponse(saved);
    }

    @Transactional
    public ConsentementResponse update(Long id, ConsentementUpdateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        ConsentementEntity consentement =
                consentementRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Consentement not found with id: " + id));

        if (!orgId.equals(consentement.getOrgId())) {
            throw new EntityNotFoundException("Consentement not found with id: " + id);
        }

        ConsentementStatus previousStatus = consentement.getStatus();

        consentement.setChannel(request.getChannel());
        consentement.setStatus(request.getStatus());

        Map<String, Object> meta =
                consentement.getMeta() != null
                        ? new HashMap<>(consentement.getMeta())
                        : new HashMap<>();
        if (request.getMeta() != null) {
            meta.putAll(request.getMeta());
        }
        meta.put("previousStatus", previousStatus.toString());
        meta.put("changedBy", changedBy());
        meta.put("changedAt", LocalDateTime.now().toString());
        consentement.setMeta(meta);

        consentement.setUpdatedAt(LocalDateTime.now());
        ConsentementEntity updated = consentementRepository.save(consentement);

        if (previousStatus != ConsentementStatus.GRANTED
                && updated.getStatus() == ConsentementStatus.GRANTED) {
            logConsentGrantedActivity(updated);
            consentEventService.emitEvent(updated, "GRANTED", previousStatus, null);
        } else if (previousStatus == ConsentementStatus.GRANTED
                && updated.getStatus() == ConsentementStatus.REVOKED) {
            logConsentRevokedActivity(updated, previousStatus);
            consentEventService.emitEvent(updated, "REVOKED", previousStatus, null);
        } else if (updated.getStatus() == ConsentementStatus.EXPIRED) {
            consentEventService.emitEvent(updated, "EXPIRED", previousStatus, null);
        } else if (previousStatus != updated.getStatus()) {
            consentEventService.emitEvent(updated, "STATUS_CHANGED", previousStatus, null);
        }

        return consentementMapper.toResponse(updated);
    }

    @Transactional(readOnly = true)
    public ConsentementResponse getById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        ConsentementEntity consentement =
                consentementRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Consentement not found with id: " + id));

        if (!orgId.equals(consentement.getOrgId())) {
            throw new EntityNotFoundException("Consentement not found with id: " + id);
        }

        return consentementMapper.toResponse(consentement);
    }

    @Transactional(readOnly = true)
    public List<ConsentementResponse> listByDossier(Long dossierId) {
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
                                                "Dossier not found with id: " + dossierId));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + dossierId);
        }

        List<ConsentementEntity> consentements = consentementRepository.findByDossierId(dossierId);
        return consentements.stream()
                .map(consentementMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<ConsentementResponse> listByDossierAndChannel(
            Long dossierId, com.example.backend.entity.enums.ConsentementChannel channel) {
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
                                                "Dossier not found with id: " + dossierId));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + dossierId);
        }

        List<ConsentementEntity> consentements;
        if (channel != null) {
            consentements =
                    consentementRepository.findByDossierIdAndChannelOrderByUpdatedAtDesc(
                            dossierId, channel);
        } else {
            consentements = consentementRepository.findByDossierIdOrderByUpdatedAtDesc(dossierId);
        }

        return consentements.stream()
                .map(consentementMapper::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<ConsentementResponse> listByDossierAndChannelPaginated(
            Long dossierId,
            com.example.backend.entity.enums.ConsentementChannel channel,
            int page,
            int size) {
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
                                                "Dossier not found with id: " + dossierId));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException("Dossier not found with id: " + dossierId);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "updatedAt"));

        Page<ConsentementEntity> consentements;
        if (channel != null) {
            consentements =
                    consentementRepository.findByDossierIdAndChannel(dossierId, channel, pageable);
        } else {
            consentements = consentementRepository.findByDossierId(dossierId, pageable);
        }

        return consentements.map(consentementMapper::toResponse);
    }

    /** Accords et refus d'une personne, tous dossiers confondus, du plus récent au plus ancien. */
    @Transactional(readOnly = true)
    public List<ConsentementResponse> listByContact(Long contactId) {
        return consentementRepository
                .findByContactIdOrderByUpdatedAtDescIdDesc(requireContact(contactId).getId())
                .stream()
                .map(consentementMapper::toResponse)
                .toList();
    }

    private com.example.backend.people.ContactRepository contacts;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setContacts(com.example.backend.people.ContactRepository contacts) {
        this.contacts = contacts;
    }

    private com.example.backend.people.ContactEntity requireContact(Long id) {
        String orgId = TenantContext.getOrgId();
        return contacts.findById(id)
                .filter(c -> c.getOrgId().equals(orgId) && c.getArchivedAt() == null)
                .filter(
                        c ->
                                com.example.backend.security.AccessPolicy.canSeeContact(
                                        c.isConfidential(), c.getCreatedBy()))
                .orElseThrow(() -> new EntityNotFoundException("Contact introuvable"));
    }

    private void logConsentGrantedActivity(ConsentementEntity consentement) {
        if (activityService != null && consentement.getDossier() != null) {
            try {
                String description =
                        String.format(
                                "Consent granted for %s via %s",
                                consentement.getConsentType(), consentement.getChannel());

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("consentementId", consentement.getId());
                metadata.put("channel", consentement.getChannel().name());
                metadata.put("consentType", consentement.getConsentType().name());
                metadata.put("status", consentement.getStatus().name());
                if (consentement.getMeta() != null) {
                    metadata.put("consentMeta", consentement.getMeta());
                }
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        consentement.getDossier().getId(),
                        ActivityType.CONSENT_GRANTED,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log CONSENT_GRANTED activity for consentement {}: {}",
                        consentement.getId(),
                        e.getMessage(),
                        e);
            }
        }
    }

    private void logConsentRevokedActivity(
            ConsentementEntity consentement, ConsentementStatus previousStatus) {
        if (activityService != null && consentement.getDossier() != null) {
            try {
                String description =
                        String.format(
                                "Consent revoked for %s via %s",
                                consentement.getConsentType(), consentement.getChannel());

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("consentementId", consentement.getId());
                metadata.put("channel", consentement.getChannel().name());
                metadata.put("consentType", consentement.getConsentType().name());
                metadata.put("status", consentement.getStatus().name());
                metadata.put("previousStatus", previousStatus.name());
                if (consentement.getMeta() != null) {
                    metadata.put("consentMeta", consentement.getMeta());
                }
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        consentement.getDossier().getId(),
                        ActivityType.CONSENT_REVOKED,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log CONSENT_REVOKED activity for consentement {}: {}",
                        consentement.getId(),
                        e.getMessage(),
                        e);
            }
        }
    }

    @Transactional
    public ConsentementResponse renew(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        ConsentementEntity consentement =
                consentementRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Consentement not found with id: " + id));

        if (!orgId.equals(consentement.getOrgId())) {
            throw new EntityNotFoundException("Consentement not found with id: " + id);
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime newExpiresAt = now.plusYears(1);

        LocalDateTime oldExpiresAt = consentement.getExpiresAt();
        consentement.setExpiresAt(newExpiresAt);
        consentement.setUpdatedAt(now);

        Map<String, Object> meta =
                consentement.getMeta() != null
                        ? new HashMap<>(consentement.getMeta())
                        : new HashMap<>();
        meta.put("previousExpiresAt", oldExpiresAt != null ? oldExpiresAt.toString() : null);
        meta.put("renewedAt", now.toString());
        meta.put("renewedBy", orgId);
        consentement.setMeta(meta);

        ConsentementEntity updated = consentementRepository.save(consentement);

        logConsentRenewedActivity(updated, oldExpiresAt);

        Map<String, Object> renewalMetadata = new HashMap<>();
        renewalMetadata.put(
                "previousExpiresAt", oldExpiresAt != null ? oldExpiresAt.toString() : null);
        renewalMetadata.put("newExpiresAt", newExpiresAt.toString());
        consentEventService.emitEvent(updated, "RENEWED", updated.getStatus(), renewalMetadata);

        return consentementMapper.toResponse(updated);
    }

    private void logConsentRenewedActivity(
            ConsentementEntity consentement, LocalDateTime oldExpiresAt) {
        if (activityService != null && consentement.getDossier() != null) {
            try {
                String description =
                        String.format(
                                "Consent renewed for %s via %s until %s",
                                consentement.getConsentType(),
                                consentement.getChannel(),
                                consentement.getExpiresAt() != null
                                        ? consentement.getExpiresAt().format(DATE_FORMATTER)
                                        : "no expiration");

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("consentementId", consentement.getId());
                metadata.put("channel", consentement.getChannel().name());
                metadata.put("consentType", consentement.getConsentType().name());
                metadata.put("status", consentement.getStatus().name());
                metadata.put(
                        "previousExpiresAt", oldExpiresAt != null ? oldExpiresAt.toString() : null);
                metadata.put(
                        "newExpiresAt",
                        consentement.getExpiresAt() != null
                                ? consentement.getExpiresAt().toString()
                                : null);
                if (consentement.getMeta() != null) {
                    metadata.put("consentMeta", consentement.getMeta());
                }
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        consentement.getDossier().getId(),
                        ActivityType.CONSENT_RENEWED,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log CONSENT_RENEWED activity for consentement {}: {}",
                        consentement.getId(),
                        e.getMessage(),
                        e);
            }
        }
    }

    public void sendExpirationReminder(ConsentementEntity consent) {
        if (consent.getDossier() == null) {
            logger.warn("Consent {} has no dossier. Skipping reminder.", consent.getId());
            return;
        }

        if (consent.getExpiresAt() == null) {
            logger.warn("Consent {} has no expiration date. Skipping reminder.", consent.getId());
            return;
        }

        Dossier dossier = consent.getDossier();
        String clientName = dossier.getLeadName();
        if (clientName == null || clientName.trim().isEmpty()) {
            clientName = "Client";
        }

        String expiryDate = consent.getExpiresAt().format(DATE_FORMATTER);
        String consentTypeLabel = getConsentTypeLabel(consent.getConsentType());
        String channelLabel = getChannelLabel(consent.getChannel());

        String messageContent =
                String.format(
                        "Bonjour %s, votre consentement pour %s via %s expire le %s. Veuillez le"
                                + " renouveler pour continuer à recevoir nos communications.",
                        clientName, consentTypeLabel, channelLabel, expiryDate);

        String recipientContact = getRecipientContact(dossier, consent);
        if (recipientContact == null || recipientContact.trim().isEmpty()) {
            logger.warn(
                    "Dossier {} has no contact for channel {}. Skipping reminder for consent {}.",
                    dossier.getId(),
                    consent.getChannel(),
                    consent.getId());
            return;
        }

        MessageChannel messageChannel = mapConsentChannelToMessageChannel(consent.getChannel());

        logger.info(
                "Sending expiration reminder for consent {} to {} via {}",
                consent.getId(),
                recipientContact,
                messageChannel);

        Map<String, Object> payload = new HashMap<>();
        payload.put("body", messageContent);

        try {
            outboundMessageService.createOutboundMessage(
                    dossier.getId(),
                    messageChannel,
                    recipientContact,
                    null,
                    "Rappel d'expiration de consentement",
                    payload,
                    "consent_expiration_reminder_" + consent.getId(),
                    ConsentementType.MARKETING);

            logger.info("Expiration reminder queued for consent {}", consent.getId());
        } catch (Exception e) {
            logger.error(
                    "Failed to queue expiration reminder for consent {}: {}",
                    consent.getId(),
                    e.getMessage(),
                    e);
        }
    }

    private String getConsentTypeLabel(ConsentementType type) {
        return switch (type) {
            case MARKETING -> "communications marketing";
            case TRANSACTIONNEL -> "communications transactionnelles";
            case PROFILING -> "profilage";
            case GESTIONNEL -> "communications de gestion";
            case RECHERCHE -> "recherche";
        };
    }

    private String getChannelLabel(com.example.backend.entity.enums.ConsentementChannel channel) {
        return switch (channel) {
            case EMAIL -> "email";
            case SMS -> "SMS";
            case WHATSAPP -> "WhatsApp";
            case PHONE -> "téléphone";
            case POSTAL_MAIL -> "courrier postal";
            case IN_PERSON -> "en personne";
        };
    }

    private String getRecipientContact(Dossier dossier, ConsentementEntity consent) {
        return switch (consent.getChannel()) {
            case EMAIL -> dossier.getLeadEmail();
            case SMS, WHATSAPP, PHONE -> dossier.getLeadPhone();
            case POSTAL_MAIL, IN_PERSON -> null;
        };
    }

    private MessageChannel mapConsentChannelToMessageChannel(
            com.example.backend.entity.enums.ConsentementChannel channel) {
        return switch (channel) {
            case EMAIL -> MessageChannel.EMAIL;
            case SMS -> MessageChannel.SMS;
            case WHATSAPP -> MessageChannel.WHATSAPP;
            case PHONE -> MessageChannel.PHONE;
            case POSTAL_MAIL, IN_PERSON ->
                    throw new IllegalArgumentException(
                            "Channel " + channel + " does not support digital messages");
        };
    }
}
