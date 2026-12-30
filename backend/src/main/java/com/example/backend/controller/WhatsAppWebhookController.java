package com.example.backend.controller;

import com.example.backend.dto.WhatsAppWebhookPayload;
import com.example.backend.service.WhatsAppMessageProcessingService;
import com.example.backend.service.WhatsAppWebhookSignatureValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks/whatsapp")
public class WhatsAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);

    private static final String ORG_ID_HEADER = "X-Org-Id";
    private static final String SIGNATURE_HEADER = "X-Hub-Signature-256";

    private final WhatsAppMessageProcessingService messageProcessingService;
    private final WhatsAppWebhookSignatureValidator signatureValidator;
    private final ObjectMapper objectMapper;

    /**
     * Organisation d'un webhook Meta, retrouvée par son numéro WhatsApp ; absent dans certains
     * tests.
     */
    private com.example.backend.repository.WhatsAppProviderConfigRepository
            providerConfigRepository;

    /**
     * « Verify token » saisi dans Meta (WhatsApp > Configuration). Vide : tout jeton accepté, avec
     * un avertissement (à éviter hors développement).
     */
    @org.springframework.beans.factory.annotation.Value("${whatsapp.webhook.verify-token:}")
    private String verifyTokenExpected = "";

    public WhatsAppWebhookController(
            WhatsAppMessageProcessingService messageProcessingService,
            WhatsAppWebhookSignatureValidator signatureValidator,
            ObjectMapper objectMapper) {
        this.messageProcessingService = messageProcessingService;
        this.signatureValidator = signatureValidator;
        this.objectMapper = objectMapper;
    }

    private com.example.backend.integrations.WhatsAppConfigService whatsAppConfigService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setWhatsAppConfigService(
            com.example.backend.integrations.WhatsAppConfigService service) {
        this.whatsAppConfigService = service;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setProviderConfigRepository(
            com.example.backend.repository.WhatsAppProviderConfigRepository repository) {
        this.providerConfigRepository = repository;
    }

    private com.example.backend.whatsapptemplates.WhatsAppTemplateService templateService;
    private com.example.backend.repository.WhatsAppTemplateRepository templateRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTemplates(
            com.example.backend.whatsapptemplates.WhatsAppTemplateService service,
            com.example.backend.repository.WhatsAppTemplateRepository repository) {
        this.templateService = service;
        this.templateRepository = repository;
    }

    @GetMapping("/inbound")
    public ResponseEntity<String> verifyWebhook(
            @RequestParam("hub.mode") String mode,
            @RequestParam("hub.verify_token") String verifyToken,
            @RequestParam("hub.challenge") String challenge) {

        log.info("WhatsApp webhook verification request received, mode={}", mode);

        if ("subscribe".equalsIgnoreCase(mode)) {
            // Jeton d'une agence qui a saisi sa propre configuration Meta (lot 3 bis).
            if (whatsAppConfigService != null
                    && whatsAppConfigService.isKnownVerifyToken(verifyToken)) {
                return ResponseEntity.ok(challenge);
            }
            if (verifyTokenExpected == null || verifyTokenExpected.isBlank()) {
                log.warn(
                        "whatsapp.webhook.verify-token non configuré : jeton de vérification accepté"
                                + " sans contrôle");
                return ResponseEntity.ok(challenge);
            }
            if (verifyTokenExpected.equals(verifyToken)) {
                return ResponseEntity.ok(challenge);
            }
            log.warn("WhatsApp webhook verification failed: verify token mismatch");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
        }

        log.warn("WhatsApp webhook verification failed, mode={}", mode);
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
    }

    @PostMapping("/inbound")
    public ResponseEntity<String> receiveInboundWebhook(
            @RequestBody String payload,
            @RequestHeader(value = ORG_ID_HEADER, required = false) String orgId,
            @RequestHeader(value = SIGNATURE_HEADER, required = false) String signature) {

        // Meta n'envoie pas X-Org-Id : l'organisation est celle du numéro WhatsApp qui a reçu le
        // message (metadata.phone_number_id). Dans ce cas la signature Meta est obligatoire.
        if (orgId == null || orgId.isBlank()) {
            orgId = orgFromPayload(payload);
        }
        log.info("WhatsApp inbound webhook received for orgId={}", orgId);

        if (orgId == null || orgId.isBlank()) {
            // Numéro WhatsApp reçu de Meta, à comparer avec
            // whatsapp_provider_config.phone_number_id
            log.warn(
                    "Missing organization context for WhatsApp webhook: no enabled configuration for"
                            + " phone_number_id={}",
                    phoneNumberIdOf(payload));
            return ResponseEntity.badRequest().body("Missing organization context");
        }
        // Signature Meta toujours exigée, X-Org-Id ou non : sans elle, n'importe qui connaissant
        // l'identifiant d'une agence pourrait lui faire « recevoir » un faux message (faux dossier,
        // fausse question à Atlas IA au nom d'un agent relié).
        if (signature == null || signature.isBlank()) {
            log.warn("Unsigned WhatsApp webhook rejected for orgId={}", orgId);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Missing signature");
        }

        try {
            if (!signatureValidator.validateSignature(payload, signature, orgId)) {
                log.warn("Invalid WhatsApp webhook signature for orgId={}", orgId);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid signature");
            }

            WhatsAppWebhookPayload webhookPayload =
                    objectMapper.readValue(payload, WhatsAppWebhookPayload.class);

            messageProcessingService.processInboundMessage(webhookPayload, orgId);
            for (TemplateEvent event : templateEvents(payload)) {
                if (templateService != null) {
                    templateService.onMetaDecision(
                            orgId, event.id(), event.event(), event.category(), event.reason());
                }
            }

            return ResponseEntity.ok("OK");
        } catch (Exception e) {
            log.error("Error processing WhatsApp inbound webhook for orgId={}", orgId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /** Décision de Meta sur un modèle de message ({@code message_template_status_update}). */
    private record TemplateEvent(
            String account, String id, String event, String category, String reason) {}

    private java.util.List<TemplateEvent> templateEvents(String payload) {
        java.util.List<TemplateEvent> found = new java.util.ArrayList<>();
        try {
            for (com.fasterxml.jackson.databind.JsonNode entry :
                    objectMapper.readTree(payload).path("entry")) {
                for (com.fasterxml.jackson.databind.JsonNode change : entry.path("changes")) {
                    com.fasterxml.jackson.databind.JsonNode value = change.path("value");
                    if ("message_template_status_update".equals(change.path("field").asText())
                            && value.hasNonNull("message_template_id")) {
                        found.add(
                                new TemplateEvent(
                                        entry.path("id").asText(),
                                        value.path("message_template_id").asText(),
                                        value.path("event").asText(null),
                                        value.path("message_template_category").asText(null),
                                        value.path("reason").asText(null)));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Unreadable WhatsApp template event");
        }
        return found;
    }

    /**
     * Cet événement ne porte pas de numéro : l'agence est celle du compte WhatsApp Business qui
     * possède ce modèle. La signature est ensuite vérifiée avec la clé de cette agence.
     */
    private String orgFromTemplateEvent(String payload) {
        if (templateRepository == null) {
            return null;
        }
        for (TemplateEvent event : templateEvents(payload)) {
            for (com.example.backend.entity.WhatsAppTemplate t :
                    templateRepository.findByWhatsAppTemplateId(event.id())) {
                if (providerConfigRepository
                        .findByOrgId(t.getOrgId())
                        .filter(c -> Boolean.TRUE.equals(c.getEnabled()))
                        .filter(c -> event.account().equals(c.getBusinessAccountId()))
                        .isPresent()) {
                    return t.getOrgId();
                }
            }
        }
        return null;
    }

    /** phone_number_id du premier changement du webhook, ou null. */
    private String phoneNumberIdOf(String payload) {
        if (payload == null) {
            return null;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode id =
                    objectMapper
                            .readTree(payload)
                            .path("entry")
                            .path(0)
                            .path("changes")
                            .path(0)
                            .path("value")
                            .path("metadata")
                            .path("phone_number_id");
            return id.isTextual() && !id.asText().isBlank() ? id.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Organisation configurée pour le phone_number_id du premier changement du webhook. */
    private String orgFromPayload(String payload) {
        if (providerConfigRepository == null) {
            return null;
        }
        String phoneNumberId = phoneNumberIdOf(payload);
        if (phoneNumberId == null) {
            return orgFromTemplateEvent(payload);
        }
        try {
            return providerConfigRepository
                    .findFirstByPhoneNumberIdAndEnabledTrue(phoneNumberId)
                    .map(com.example.backend.entity.WhatsAppProviderConfig::getOrgId)
                    .orElse(null);
        } catch (Exception e) {
            return null;
        }
    }
}
