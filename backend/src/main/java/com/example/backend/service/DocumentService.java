package com.example.backend.service;

import com.example.backend.dto.DocumentMapper;
import com.example.backend.dto.DocumentResponse;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.exception.FileValidationException;
import com.example.backend.pieces.DossierPieceService;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentService {

    private static final Logger logger = LoggerFactory.getLogger(DocumentService.class);

    private static final List<String> ALLOWED_CONTENT_TYPES =
            Arrays.asList(
                    "application/pdf",
                    "image/jpeg",
                    "image/jpg",
                    "image/png",
                    "image/gif",
                    "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "text/plain",
                    "text/csv");

    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024;

    private final DocumentRepository documentRepository;
    private final DossierRepository dossierRepository;
    private final DocumentMapper documentMapper;
    private final FileStorageStrategy fileStorageStrategy;
    private final DossierPieceService pieces;

    @Value("${storage.max-file-size:10485760}")
    private long maxFileSize;

    public DocumentService(
            DocumentRepository documentRepository,
            DossierRepository dossierRepository,
            DocumentMapper documentMapper,
            FileStorageStrategy fileStorageStrategy,
            DossierPieceService pieces) {
        this.documentRepository = documentRepository;
        this.dossierRepository = dossierRepository;
        this.documentMapper = documentMapper;
        this.fileStorageStrategy = fileStorageStrategy;
        this.pieces = pieces;
    }

    /**
     * Enregistre un document produit par Atlas (pas un fichier envoyé par l'utilisateur : pas de
     * contrôle de type ni d'analyse antivirus), par exemple le projet de compromis.
     */
    @Transactional
    public DocumentResponse storeGenerated(
            Long dossierId, String fileName, byte[] content, String contentType, String category) {
        String orgId = TenantContext.getOrgId();
        Dossier dossier =
                dossierRepository
                        .findById(dossierId)
                        .filter(d -> orgId != null && orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: " + dossierId));
        String storagePath =
                fileStorageStrategy.store(
                        orgId,
                        dossier.getId(),
                        fileName,
                        new java.io.ByteArrayInputStream(content),
                        content.length,
                        contentType);
        DocumentEntity document = new DocumentEntity();
        document.setOrgId(orgId);
        document.setDossierId(dossier.getId());
        document.setFileName(fileName);
        document.setFileType(extractFileType(fileName));
        document.setFileSize((long) content.length);
        document.setStoragePath(storagePath);
        document.setContentType(contentType);
        document.setCategory(category);
        document.setUploadedBy(getCurrentUserId());
        LocalDateTime now = LocalDateTime.now();
        document.setCreatedAt(now);
        document.setUpdatedAt(now);
        return documentMapper.toResponse(documentRepository.save(document));
    }

    @Transactional
    public DocumentResponse upload(Long dossierId, MultipartFile file, String category) {
        return upload(dossierId, file, category, null);
    }

    /**
     * @param pieceCode pièce attendue du dossier que ce document justifie (SF-03 EX-CRM-061) ; vide
     *     pour un document sans pièce
     */
    @Transactional
    public DocumentResponse upload(
            Long dossierId, MultipartFile file, String category, String pieceCode) {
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

        validateFile(file);
        // Avant d'enregistrer le fichier : une pièce que ce type n'attend pas est refusée (400).
        String piece = pieces.codeForUpload(dossier, pieceCode);

        performVirusScan(file);

        try {
            String fileName = file.getOriginalFilename();
            String contentType = file.getContentType();
            long size = file.getSize();

            InputStream inputStream = file.getInputStream();
            String storagePath =
                    fileStorageStrategy.store(
                            orgId, dossierId, fileName, inputStream, size, contentType);

            DocumentEntity document = new DocumentEntity();
            document.setOrgId(orgId);
            document.setDossierId(dossierId);
            document.setFileName(fileName);
            document.setFileType(extractFileType(fileName));
            document.setFileSize(size);
            document.setStoragePath(storagePath);
            document.setContentType(contentType);
            document.setCategory(category);
            document.setPieceCode(piece);
            document.setUploadedBy(getCurrentUserId());

            LocalDateTime now = LocalDateTime.now();
            document.setCreatedAt(now);
            document.setUpdatedAt(now);

            DocumentEntity saved = documentRepository.save(document);

            logger.info(
                    "Document uploaded successfully: id={}, fileName={}, dossierId={}, category={}",
                    saved.getId(),
                    fileName,
                    dossierId,
                    category);

            return documentMapper.toResponse(saved);
        } catch (Exception e) {
            logger.error("Failed to upload document for dossier: {}", dossierId, e);
            throw new RuntimeException("Failed to upload document", e);
        }
    }

    @Transactional(readOnly = true)
    public InputStream download(Long documentId) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        DocumentEntity document =
                documentRepository
                        .findById(documentId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Document not found with id: " + documentId));

        if (!orgId.equals(document.getOrgId())) {
            throw new EntityNotFoundException("Document not found with id: " + documentId);
        }

        return fileStorageStrategy.retrieve(document.getStoragePath());
    }

    /** Rattache un document à une pièce attendue de son dossier, ou le détache (code vide). */
    @Transactional
    public DocumentResponse setPiece(Long documentId, String pieceCode) {
        return documentMapper.toResponse(pieces.attach(documentId, pieceCode));
    }

    /** L'agent montre ou cache un document dans l'espace client du dossier. */
    @Transactional
    public DocumentResponse setSharedWithClient(Long documentId, boolean shared) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        DocumentEntity document =
                documentRepository
                        .findById(documentId)
                        .filter(d -> orgId.equals(d.getOrgId()))
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Document not found with id: " + documentId));
        document.setSharedWithClient(shared);
        return documentMapper.toResponse(documentRepository.save(document));
    }

    @Transactional
    public void delete(Long documentId) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        DocumentEntity document =
                documentRepository
                        .findById(documentId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Document not found with id: " + documentId));

        if (!orgId.equals(document.getOrgId())) {
            throw new EntityNotFoundException("Document not found with id: " + documentId);
        }

        fileStorageStrategy.delete(document.getStoragePath());

        documentRepository.delete(document);

        logger.info(
                "Document deleted successfully: id={}, fileName={}",
                documentId,
                document.getFileName());
    }

    @Transactional(readOnly = true)
    public DocumentResponse getById(Long documentId) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        DocumentEntity document =
                documentRepository
                        .findById(documentId)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Document not found with id: " + documentId));

        if (!orgId.equals(document.getOrgId())) {
            throw new EntityNotFoundException("Document not found with id: " + documentId);
        }

        return documentMapper.toResponse(document);
    }

    @Transactional(readOnly = true)
    public Page<DocumentResponse> listByDossier(Long dossierId, Pageable pageable) {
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

        Page<DocumentEntity> documents = documentRepository.findByDossierId(dossierId, pageable);
        return documents.map(documentMapper::toResponse);
    }

    private void validateFile(MultipartFile file) {
        if (file.isEmpty()) {
            throw new FileValidationException("File is empty");
        }

        if (file.getSize() > maxFileSize) {
            throw new FileValidationException(
                    "File size exceeds maximum allowed size of " + maxFileSize + " bytes");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new FileValidationException("File type not allowed: " + contentType);
        }

        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.contains("..")) {
            throw new FileValidationException("Invalid file name");
        }
    }

    private void performVirusScan(MultipartFile file) {
        logger.info("Virus scan placeholder - file: {}", file.getOriginalFilename());
    }

    private String extractFileType(String fileName) {
        if (fileName == null) {
            return null;
        }
        int lastDotIndex = fileName.lastIndexOf('.');
        if (lastDotIndex > 0 && lastDotIndex < fileName.length() - 1) {
            return fileName.substring(lastDotIndex + 1).toLowerCase();
        }
        return null;
    }

    private String getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Jwt) {
            Jwt jwt = (Jwt) authentication.getPrincipal();
            return jwt.getSubject();
        }
        return "system";
    }
}
