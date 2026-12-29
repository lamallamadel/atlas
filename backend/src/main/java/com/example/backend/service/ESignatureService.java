package com.example.backend.service;

import com.example.backend.dto.SignatureRequestRequest;
import com.example.backend.entity.ContractTemplateEntity;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.SignatureRequestEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.SignatureStatus;
import com.example.backend.esign.DocuSignClient;
import com.example.backend.repository.ContractTemplateRepository;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.SignatureRequestRepository;
import com.example.backend.workflow.DossierStatusCodes;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ESignatureService {

    private static final Logger logger = LoggerFactory.getLogger(ESignatureService.class);
    private static final String PDF = "application/pdf";

    private final SignatureRequestRepository signatureRequestRepository;
    private final ContractTemplateRepository contractTemplateRepository;
    private final DossierRepository dossierRepository;
    private final DocumentRepository documentRepository;
    private final DocumentService documentService;
    private final DossierStatusTransitionService dossierStatusTransitionService;
    private final ObjectMapper objectMapper;
    private final DocuSignClient docuSign;
    private final FileStorageStrategy fileStorageStrategy;

    public ESignatureService(
            SignatureRequestRepository signatureRequestRepository,
            ContractTemplateRepository contractTemplateRepository,
            DossierRepository dossierRepository,
            DocumentRepository documentRepository,
            DocumentService documentService,
            DossierStatusTransitionService dossierStatusTransitionService,
            ObjectMapper objectMapper,
            DocuSignClient docuSign,
            FileStorageStrategy fileStorageStrategy) {
        this.signatureRequestRepository = signatureRequestRepository;
        this.contractTemplateRepository = contractTemplateRepository;
        this.dossierRepository = dossierRepository;
        this.documentRepository = documentRepository;
        this.documentService = documentService;
        this.dossierStatusTransitionService = dossierStatusTransitionService;
        this.objectMapper = objectMapper;
        this.docuSign = docuSign;
        this.fileStorageStrategy = fileStorageStrategy;
    }

    @Transactional
    public SignatureRequestEntity createSignatureRequest(
            SignatureRequestRequest request, String orgId, String userId) throws Exception {

        Dossier dossier =
                dossierRepository
                        .findById(request.getDossierId())
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new org.springframework.web.server.ResponseStatusException(
                                                org.springframework.http.HttpStatus.NOT_FOUND,
                                                "Dossier introuvable"));

        if (request.getTemplateId() != null
                && contractTemplateRepository
                        .findById(request.getTemplateId())
                        .filter(t -> orgId.equals(t.getOrgId()))
                        .isEmpty()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Modèle de contrat introuvable");
        }
        SignatureRequestEntity signatureRequest = new SignatureRequestEntity();
        signatureRequest.setOrgId(orgId);
        signatureRequest.setCreatedBy(userId);
        signatureRequest.setDossierId(request.getDossierId());
        signatureRequest.setTemplateId(request.getTemplateId());
        signatureRequest.setSubject(request.getSubject());
        signatureRequest.setEmailMessage(request.getEmailMessage());
        signatureRequest.setStatus(SignatureStatus.PENDING);
        signatureRequest.setSigners(objectMapper.writeValueAsString(request.getSigners()));

        if (request.getExpirationDays() != null) {
            signatureRequest.setExpiresAt(
                    LocalDateTime.now().plusDays(request.getExpirationDays()));
        }

        signatureRequest = signatureRequestRepository.save(signatureRequest);

        return signatureRequest;
    }

    @Transactional
    public SignatureRequestEntity sendForSignature(Long signatureRequestId, String orgId)
            throws Exception {
        SignatureRequestEntity signatureRequest =
                signatureRequestRepository
                        .findByIdAndOrgId(signatureRequestId, orgId)
                        .orElseThrow(
                                () ->
                                        new org.springframework.web.server.ResponseStatusException(
                                                org.springframework.http.HttpStatus.NOT_FOUND,
                                                "Demande de signature introuvable"));

        if (signatureRequest.getStatus() != SignatureStatus.PENDING) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "ALREADY_SENT: cette demande a déjà été envoyée.");
        }

        if (!docuSign.configured()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "ESIGN_NOT_CONFIGURED: la signature électronique (DocuSign) n'est pas"
                            + " configurée sur cette plateforme.");
        }
        signatureRequest.setEnvelopeId(docuSign.send(createEnvelope(signatureRequest)));
        signatureRequest.setStatus(SignatureStatus.SENT);
        signatureRequest.setSentAt(LocalDateTime.now());
        signatureRequest = signatureRequestRepository.save(signatureRequest);
        logger.info("Envelope sent successfully: {}", signatureRequest.getEnvelopeId());

        return signatureRequest;
    }

    private Map<String, Object> createEnvelope(SignatureRequestEntity signatureRequest)
            throws IOException {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("emailSubject", signatureRequest.getSubject());
        if (signatureRequest.getEmailMessage() != null) {
            envelope.put("emailBlurb", signatureRequest.getEmailMessage());
        }
        envelope.put("status", "sent");

        if (signatureRequest.getTemplateId() != null) {
            ContractTemplateEntity template =
                    contractTemplateRepository
                            .findByIdAndOrgId(
                                    signatureRequest.getTemplateId(), signatureRequest.getOrgId())
                            .orElseThrow(() -> new IllegalArgumentException("Template not found"));
            envelope.put(
                    "documents",
                    List.of(
                            Map.of(
                                    "documentBase64",
                                    getTemplateAsBase64(template),
                                    "name",
                                    template.getFileName(),
                                    "fileExtension",
                                    "pdf",
                                    "documentId",
                                    "1")));
        }

        List<SignatureRequestRequest.SignerInfo> signers =
                objectMapper.readValue(
                        signatureRequest.getSigners(),
                        objectMapper
                                .getTypeFactory()
                                .constructCollectionType(
                                        List.class, SignatureRequestRequest.SignerInfo.class));

        List<Map<String, Object>> recipients = new ArrayList<>();
        for (int i = 0; i < signers.size(); i++) {
            SignatureRequestRequest.SignerInfo signer = signers.get(i);
            String recipientId = String.valueOf(i + 1);
            Integer order = signer.getRoutingOrder();
            recipients.add(
                    Map.of(
                            "email",
                            signer.getEmail(),
                            "name",
                            signer.getName(),
                            "recipientId",
                            recipientId,
                            "routingOrder",
                            order == null ? recipientId : order.toString(),
                            "tabs",
                            Map.of(
                                    "signHereTabs",
                                    List.of(
                                            Map.of(
                                                    "documentId",
                                                    "1",
                                                    "pageNumber",
                                                    "1",
                                                    "recipientId",
                                                    recipientId,
                                                    "tabLabel",
                                                    "SignHereTab",
                                                    "xPosition",
                                                    "100",
                                                    "yPosition",
                                                    "100")))));
        }
        envelope.put("recipients", Map.of("signers", recipients));
        return envelope;
    }

    @Transactional
    public void handleWebhookEvent(
            String envelopeId, String eventType, String orgId, String webhookPayload)
            throws Exception {
        SignatureRequestEntity signatureRequest =
                signatureRequestRepository
                        .findByEnvelopeIdAndOrgId(envelopeId, orgId)
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Signature request not found for envelope: "
                                                        + envelopeId));

        List<Object> auditTrail = new ArrayList<>();
        if (signatureRequest.getAuditTrail() != null) {
            auditTrail = objectMapper.readValue(signatureRequest.getAuditTrail(), List.class);
        }
        auditTrail.add(objectMapper.readValue(webhookPayload, Object.class));
        signatureRequest.setAuditTrail(objectMapper.writeValueAsString(auditTrail));

        switch (eventType.toLowerCase()) {
            case "envelope-sent":
                signatureRequest.setStatus(SignatureStatus.SENT);
                signatureRequest.setSentAt(LocalDateTime.now());
                break;
            case "envelope-delivered":
            case "recipient-viewing":
                signatureRequest.setStatus(SignatureStatus.VIEWED);
                signatureRequest.setViewedAt(LocalDateTime.now());
                break;
            case "recipient-signed":
                signatureRequest.setStatus(SignatureStatus.SIGNED);
                signatureRequest.setSignedAt(LocalDateTime.now());
                break;
            case "envelope-completed":
                signatureRequest.setStatus(SignatureStatus.COMPLETED);
                signatureRequest.setCompletedAt(LocalDateTime.now());
                downloadAndStoreSignedDocument(signatureRequest);
                triggerWorkflowIfNeeded(signatureRequest);
                break;
            case "envelope-declined":
                signatureRequest.setStatus(SignatureStatus.DECLINED);
                signatureRequest.setDeclinedAt(LocalDateTime.now());
                break;
            case "envelope-voided":
                signatureRequest.setStatus(SignatureStatus.VOIDED);
                signatureRequest.setVoidedAt(LocalDateTime.now());
                break;
        }

        signatureRequestRepository.save(signatureRequest);
    }

    /** Contrat signé et certificat : lus tous les deux chez DocuSign, puis rangés, puis référencés. */
    private void downloadAndStoreSignedDocument(SignatureRequestEntity signatureRequest) {
        if (signatureRequest.getSignedDocumentId() != null) {
            return; // DocuSign répète parfois le même événement
        }
        String orgId = signatureRequest.getOrgId();
        Long dossierId = signatureRequest.getDossierId();
        byte[] contract = docuSign.signedDocument(signatureRequest.getEnvelopeId());
        byte[] certificate = docuSign.certificate(signatureRequest.getEnvelopeId());

        String fileName = "signed_contract_" + signatureRequest.getId() + ".pdf";
        DocumentEntity document = new DocumentEntity();
        document.setOrgId(orgId);
        document.setDossierId(dossierId);
        document.setFileName(fileName);
        document.setFileType("pdf");
        document.setContentType(PDF);
        document.setFileSize((long) contract.length);
        document.setStoragePath(
                fileStorageStrategy.store(
                        orgId,
                        dossierId,
                        fileName,
                        new ByteArrayInputStream(contract),
                        contract.length,
                        PDF));
        document.setUploadedBy(signatureRequest.getCreatedBy());
        document.setCategory("SIGNED_CONTRACT");
        document.setCreatedBy(signatureRequest.getCreatedBy());
        document = documentRepository.save(document);

        signatureRequest.setSignedDocumentId(document.getId());
        signatureRequest.setCertificatePath(
                fileStorageStrategy.storeInFolder(
                        orgId,
                        "signatures",
                        "certificat_" + signatureRequest.getId() + ".pdf",
                        new ByteArrayInputStream(certificate),
                        certificate.length,
                        PDF));
        logger.info("Signed document stored: {}", document.getId());
    }

    private void triggerWorkflowIfNeeded(SignatureRequestEntity signatureRequest) {
        if (signatureRequest.getWorkflowTriggered()) {
            return;
        }

        try {
            Dossier dossier =
                    dossierRepository
                            .findById(signatureRequest.getDossierId())
                            .orElseThrow(() -> new IllegalArgumentException("Dossier not found"));

            DossierStatus fromStatus = dossier.getStatus();
            DossierStatus toStatus = DossierStatus.APPOINTMENT;

            // Workflow du type de dossier : pas de code du pipeline des leads sur un mandat.
            if (dossierStatusTransitionService.workflowAllows(
                    dossier, DossierStatusCodes.CRM_VISIT_PLANNED)) {
                String fromCode = dossier.getStatusCode();
                dossier.setStatus(toStatus);
                dossierRepository.save(dossier);

                dossierStatusTransitionService.recordTransition(
                        dossier,
                        fromStatus,
                        toStatus,
                        fromCode,
                        DossierStatusCodes.CRM_VISIT_PLANNED,
                        signatureRequest.getCreatedBy(),
                        "Signature completed, transitioning to APPOINTMENT");

                signatureRequest.setWorkflowTriggered(true);
                signatureRequestRepository.save(signatureRequest);

                logger.info("Workflow triggered for dossier: {}", dossier.getId());
            } else {
                logger.warn(
                        "Transition from {} to {} not allowed for dossier {}",
                        fromStatus,
                        toStatus,
                        dossier.getId());
            }

        } catch (Exception e) {
            logger.error(
                    "Error triggering workflow for signature request: {}",
                    signatureRequest.getId(),
                    e);
        }
    }

    public List<SignatureRequestEntity> getSignatureRequestsByDossier(
            Long dossierId, String orgId) {
        return signatureRequestRepository.findByDossierIdAndOrgId(dossierId, orgId);
    }

    public SignatureRequestEntity getSignatureRequest(Long id, String orgId) {
        return signatureRequestRepository
                .findByIdAndOrgId(id, orgId)
                .orElseThrow(() -> new IllegalArgumentException("Signature request not found"));
    }

    private String getTemplateAsBase64(ContractTemplateEntity template) throws IOException {
        try (InputStream in = fileStorageStrategy.retrieve(template.getStoragePath())) {
            return Base64.getEncoder().encodeToString(in.readAllBytes());
        }
    }
}
