package com.example.backend.service;

import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.observability.MetricsService;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OutboundMessageService {

    private static final Logger logger = LoggerFactory.getLogger(OutboundMessageService.class);

    private final OutboundMessageRepository outboundMessageRepository;
    private final ConsentementRepository consentementRepository;
    private final DossierRepository dossierRepository;
    private final AuditEventService auditEventService;
    private final MetricsService metricsService;

    public OutboundMessageService(
            OutboundMessageRepository outboundMessageRepository,
            ConsentementRepository consentementRepository,
            DossierRepository dossierRepository,
            AuditEventService auditEventService,
            MetricsService metricsService) {
        this.outboundMessageRepository = outboundMessageRepository;
        this.consentementRepository = consentementRepository;
        this.dossierRepository = dossierRepository;
        this.auditEventService = auditEventService;
        this.metricsService = metricsService;
    }

    @Transactional
    public OutboundMessageEntity createOutboundMessage(
            Long dossierId,
            MessageChannel channel,
            String to,
            String templateCode,
            String subject,
            java.util.Map<String, Object> payloadJson,
            String idempotencyKey) {
        return createOutboundMessage(
                dossierId,
                channel,
                to,
                templateCode,
                subject,
                payloadJson,
                idempotencyKey,
                ConsentementType.MARKETING);
    }

    @Transactional
    public OutboundMessageEntity createOutboundMessage(
            Long dossierId,
            MessageChannel channel,
            String to,
            String templateCode,
            String subject,
            java.util.Map<String, Object> payloadJson,
            String idempotencyKey,
            ConsentementType consentType) {
        return create(
                dossierId,
                channel,
                to,
                templateCode,
                subject,
                payloadJson,
                idempotencyKey,
                consentType,
                false);
    }

    /**
     * Réponse à un client qui a écrit en premier, dans la fenêtre de service de 24 h de WhatsApp.
     *
     * <p>La politique WhatsApp n'exige l'opt-in que pour les messages proactifs envoyés hors de
     * cette fenêtre : répondre au client ne demande donc pas d'accord enregistré. L'appelant doit
     * avoir vérifié que la fenêtre est ouverte. Un refus ou un retrait explicite de l'accord «
     * suivi du dossier » reste bloquant.
     */
    @Transactional
    public OutboundMessageEntity createCustomerServiceReply(
            Long dossierId,
            MessageChannel channel,
            String to,
            java.util.Map<String, Object> payloadJson,
            String idempotencyKey) {
        return create(
                dossierId,
                channel,
                to,
                null,
                null,
                payloadJson,
                idempotencyKey,
                ConsentementType.TRANSACTIONNEL,
                true);
    }

    /**
     * Envoi demandé par l'API (un agent) : le message part vers le client d'un dossier de l'agence,
     * et vers lui seulement, sinon l'accord vérifié ne serait pas le sien. Avant (lot T4) : sans
     * dossier, aucun accord n'était vérifié, et avec un dossier le destinataire était libre. Les
     * envois internes (rappels, alertes) n'y passent pas.
     */
    @Transactional(readOnly = true)
    public void requireDossierRecipient(Long dossierId, MessageChannel channel, String to) {
        if (dossierId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "DOSSIER_REQUIRED: un message part vers le client d'un dossier.");
        }
        String orgId = TenantContext.getOrgId();
        Dossier dossier =
                dossierRepository
                        .findById(dossierId)
                        .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + dossierId));
        java.util.List<String> known = new java.util.ArrayList<>();
        if (channel == MessageChannel.EMAIL) {
            known.add(dossier.getLeadEmail());
            dossier.getParties().forEach(p -> known.add(p.getEmail()));
        } else {
            known.add(dossier.getLeadPhone());
            dossier.getParties().forEach(p -> known.add(p.getPhone()));
        }
        String wanted = contactKey(channel, to);
        boolean ok =
                wanted != null
                        && known.stream().map(k -> contactKey(channel, k)).anyMatch(wanted::equals);
        if (!ok) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "RECIPIENT_NOT_IN_DOSSIER: le destinataire n'est pas un contact de ce dossier.");
        }
    }

    private static String contactKey(MessageChannel channel, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (channel == MessageChannel.EMAIL) {
            return value.trim().toLowerCase(java.util.Locale.ROOT);
        }
        String raw = value.replace("whatsapp:", "").trim();
        return com.example.backend.owner.PhoneNumbers.normalize(raw)
                .orElse(raw.replaceAll("[^0-9]", ""));
    }

    private OutboundMessageEntity create(
            Long dossierId,
            MessageChannel channel,
            String to,
            String templateCode,
            String subject,
            java.util.Map<String, Object> payloadJson,
            String idempotencyKey,
            ConsentementType consentType,
            boolean customerServiceReply) {

        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        if (idempotencyKey == null || idempotencyKey.isEmpty()) {
            idempotencyKey = UUID.randomUUID().toString();
        }

        Optional<OutboundMessageEntity> existing =
                outboundMessageRepository.findByOrgIdAndIdempotencyKey(orgId, idempotencyKey);

        if (existing.isPresent()) {
            logger.info(
                    "Returning existing outbound message for idempotency key: {}", idempotencyKey);
            return existing.get();
        }

        if (dossierId != null) {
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

            if (customerServiceReply) {
                rejectIfOptedOut(dossierId, channel);
            } else {
                validateConsent(dossierId, channel, consentType);
            }
        }

        OutboundMessageEntity message = new OutboundMessageEntity();
        message.setOrgId(orgId);
        message.setDossierId(dossierId);
        message.setChannel(channel);
        message.setDirection("OUTBOUND");
        message.setTo(to);
        message.setTemplateCode(templateCode);
        message.setSubject(subject);
        message.setPayloadJson(payloadJson);
        message.setStatus(OutboundMessageStatus.QUEUED);
        message.setIdempotencyKey(idempotencyKey);
        message.setAttemptCount(0);
        message.setMaxAttempts(5);

        // Capture MDC context for propagation to async workers
        message.setSessionId(MDC.get("sessionId"));
        message.setRunId(MDC.get("runId"));
        message.setHypothesisId(MDC.get("hypothesisId"));

        LocalDateTime now = LocalDateTime.now();
        message.setCreatedAt(now);
        message.setUpdatedAt(now);

        OutboundMessageEntity saved = outboundMessageRepository.save(message);

        logger.info(
                "Created outbound message: id={}, orgId={}, dossierId={}, channel={}, to={}",
                saved.getId(),
                orgId,
                dossierId,
                channel,
                to);

        metricsService.incrementOutboundMessageQueued(channel.name().toLowerCase());

        if (auditEventService != null) {
            try {
                auditEventService.logEvent(
                        "OUTBOUND_MESSAGE",
                        saved.getId(),
                        "CREATED",
                        String.format(
                                "Outbound message created: channel=%s, to=%s, template=%s, consentType=%s",
                                channel, to, templateCode, consentType));
            } catch (Exception e) {
                logger.warn("Failed to log audit event for outbound message creation", e);
            }
        }

        return saved;
    }

    /** Le client a refusé ou retiré son accord « suivi du dossier » : on ne lui écrit plus. */
    private void rejectIfOptedOut(Long dossierId, MessageChannel channel) {
        List<ConsentementEntity> consents =
                consentementRepository.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId,
                        mapMessageChannelToConsentChannel(channel),
                        ConsentementType.TRANSACTIONNEL);
        if (consents.isEmpty()) {
            return;
        }
        ConsentementStatus status = consents.get(0).getStatus();
        if (status == ConsentementStatus.DENIED || status == ConsentementStatus.REVOKED) {
            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "Le client a refusé ou retiré son accord pour être contacté sur ce canal.");
        }
    }

    private void validateConsent(
            Long dossierId, MessageChannel channel, ConsentementType consentType) {
        ConsentementChannel consentChannel = mapMessageChannelToConsentChannel(channel);

        List<ConsentementEntity> consents =
                consentementRepository.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                        dossierId, consentChannel, consentType);

        if (consents.isEmpty()) {
            logger.warn(
                    "No consent found for dossier {}, channel {}, type {}",
                    dossierId,
                    channel,
                    consentType);

            if (auditEventService != null) {
                try {
                    auditEventService.logEvent(
                            "DOSSIER",
                            dossierId,
                            "BLOCKED_BY_POLICY",
                            String.format(
                                    "Outbound message blocked: no consent for channel %s, type %s",
                                    channel, consentType));
                } catch (Exception e) {
                    logger.warn("Failed to log audit event for blocked message", e);
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    String.format(
                            "Consent required: No consent found for channel %s and type %s. Message blocked by policy.",
                            channel, consentType));
        }

        ConsentementEntity latestConsent = consents.get(0);

        if (latestConsent.getStatus() != ConsentementStatus.GRANTED) {
            logger.warn(
                    "Consent not granted for dossier {}, channel {}, type {}. Status: {}",
                    dossierId,
                    channel,
                    consentType,
                    latestConsent.getStatus());

            if (auditEventService != null) {
                try {
                    auditEventService.logEvent(
                            "DOSSIER",
                            dossierId,
                            "BLOCKED_BY_POLICY",
                            String.format(
                                    "Outbound message blocked: consent status is %s for channel %s, type %s",
                                    latestConsent.getStatus(), channel, consentType));
                } catch (Exception e) {
                    logger.warn("Failed to log audit event for blocked message", e);
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    String.format(
                            "Consent required: Consent status is %s for channel %s and type %s. Message blocked by policy.",
                            latestConsent.getStatus(), channel, consentType));
        }

        if (latestConsent.getExpiresAt() != null
                && latestConsent.getExpiresAt().isBefore(LocalDateTime.now())) {
            logger.warn(
                    "Consent expired for dossier {}, channel {}, type {}. Expired at: {}",
                    dossierId,
                    channel,
                    consentType,
                    latestConsent.getExpiresAt());

            if (auditEventService != null) {
                try {
                    auditEventService.logEvent(
                            "DOSSIER",
                            dossierId,
                            "BLOCKED_BY_POLICY",
                            String.format(
                                    "Outbound message blocked: consent expired on %s for channel %s, type %s",
                                    latestConsent.getExpiresAt(), channel, consentType));
                } catch (Exception e) {
                    logger.warn("Failed to log audit event for blocked message", e);
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    String.format(
                            "Consent required: Consent expired on %s for channel %s and type %s. Message blocked by policy.",
                            latestConsent.getExpiresAt(), channel, consentType));
        }

        if (consentType == ConsentementType.MARKETING) {
            validateMarketingConsentMetadata(latestConsent, dossierId, channel);
        }

        logger.debug(
                "Consent validation passed for dossier {}, channel {}, type {}",
                dossierId,
                channel,
                consentType);
    }

    private void validateMarketingConsentMetadata(
            ConsentementEntity consent, Long dossierId, MessageChannel channel) {
        java.util.Map<String, Object> meta = consent.getMeta();

        if (meta == null) {
            logger.warn(
                    "MARKETING consent missing metadata for dossier {}, channel {}",
                    dossierId,
                    channel);

            if (auditEventService != null) {
                try {
                    auditEventService.logEvent(
                            "DOSSIER",
                            dossierId,
                            "BLOCKED_BY_POLICY",
                            String.format(
                                    "Outbound message blocked: MARKETING consent missing metadata for channel %s",
                                    channel));
                } catch (Exception e) {
                    logger.warn("Failed to log audit event for blocked message", e);
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "GDPR compliance violation: MARKETING consent requires metadata (optInTimestamp, ipAddress, doubleOptInConfirmed)");
        }

        Object optInTimestamp = meta.get("optInTimestamp");
        Object ipAddress = meta.get("ipAddress");
        Object doubleOptInConfirmed = meta.get("doubleOptInConfirmed");

        // Le double opt-in doit être confirmé (true), pas seulement renseigné.
        boolean confirmed =
                Boolean.TRUE.equals(doubleOptInConfirmed)
                        || "true".equalsIgnoreCase(String.valueOf(doubleOptInConfirmed));
        if (optInTimestamp == null || ipAddress == null || !confirmed) {
            logger.warn(
                    "MARKETING consent metadata incomplete for dossier {}, channel {}. optInTimestamp={}, ipAddress={}, doubleOptInConfirmed={}",
                    dossierId,
                    channel,
                    optInTimestamp,
                    ipAddress,
                    doubleOptInConfirmed);

            if (auditEventService != null) {
                try {
                    auditEventService.logEvent(
                            "DOSSIER",
                            dossierId,
                            "BLOCKED_BY_POLICY",
                            String.format(
                                    "Outbound message blocked: MARKETING consent incomplete metadata for channel %s (optInTimestamp=%s, ipAddress=%s, doubleOptInConfirmed=%s)",
                                    channel,
                                    optInTimestamp != null,
                                    ipAddress != null,
                                    doubleOptInConfirmed != null));
                } catch (Exception e) {
                    logger.warn("Failed to log audit event for blocked message", e);
                }
            }

            throw new ResponseStatusException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "GDPR compliance violation: MARKETING consent requires complete metadata (optInTimestamp, ipAddress, doubleOptInConfirmed)");
        }

        logger.debug(
                "MARKETING consent metadata validation passed for dossier {}, channel {}",
                dossierId,
                channel);
    }

    private ConsentementChannel mapMessageChannelToConsentChannel(MessageChannel channel) {
        return switch (channel) {
            case EMAIL -> ConsentementChannel.EMAIL;
            case SMS -> ConsentementChannel.SMS;
            case WHATSAPP -> ConsentementChannel.WHATSAPP;
            case PHONE -> ConsentementChannel.PHONE;
            default ->
                    throw new IllegalArgumentException(
                            "Unsupported message channel for consent validation: " + channel);
        };
    }

    @Transactional(readOnly = true)
    public OutboundMessageEntity getById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        OutboundMessageEntity message =
                outboundMessageRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Outbound message not found with id: " + id));

        if (!orgId.equals(message.getOrgId())) {
            throw new EntityNotFoundException("Outbound message not found with id: " + id);
        }

        return message;
    }

    @Transactional(readOnly = true)
    public List<OutboundMessageEntity> listByDossier(Long dossierId) {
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

        return outboundMessageRepository.findByDossierId(dossierId);
    }

    @Transactional(readOnly = true)
    public Page<OutboundMessageEntity> listByDossierPaginated(Long dossierId, Pageable pageable) {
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

        return outboundMessageRepository.findByDossierId(dossierId, pageable);
    }

    @Transactional
    public OutboundMessageEntity updateStatus(
            Long id, OutboundMessageStatus status, String errorCode, String errorMessage) {
        OutboundMessageEntity message =
                outboundMessageRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Outbound message not found with id: " + id));

        message.setStatus(status);
        message.setErrorCode(errorCode);
        message.setErrorMessage(errorMessage);
        message.setUpdatedAt(LocalDateTime.now());

        return outboundMessageRepository.save(message);
    }

    @Transactional
    public OutboundMessageEntity updateProviderMessageId(Long id, String providerMessageId) {
        OutboundMessageEntity message =
                outboundMessageRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Outbound message not found with id: " + id));

        message.setProviderMessageId(providerMessageId);
        message.setUpdatedAt(LocalDateTime.now());

        return outboundMessageRepository.save(message);
    }
}
