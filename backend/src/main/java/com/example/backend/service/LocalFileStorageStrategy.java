package com.example.backend.service;

import jakarta.persistence.EntityNotFoundException;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component("localFileStorage")
public class LocalFileStorageStrategy implements FileStorageStrategy {

    private static final Logger logger = LoggerFactory.getLogger(LocalFileStorageStrategy.class);

    @Value("${storage.local.base-path:./storage}")
    private String basePath;

    @Override
    public String store(
            String orgId,
            Long dossierId,
            String fileName,
            InputStream inputStream,
            long size,
            String contentType) {
        return storeInFolder(
                orgId, "dossiers/" + dossierId, fileName, inputStream, size, contentType);
    }

    @Override
    public String storeInFolder(
            String orgId,
            String folder,
            String fileName,
            InputStream inputStream,
            long size,
            String contentType) {
        try {
            String sanitizedFileName = sanitizeFileName(fileName);
            String uniqueFileName = UUID.randomUUID().toString() + "_" + sanitizedFileName;
            String relativePath = buildPath(orgId, folder, uniqueFileName);
            Path fullPath = resolve(relativePath);

            Files.createDirectories(fullPath.getParent());

            Files.copy(inputStream, fullPath, StandardCopyOption.REPLACE_EXISTING);

            logger.info("File stored successfully at: {}", relativePath);
            return relativePath;
        } catch (IOException e) {
            logger.error("Failed to store file: {}", fileName, e);
            throw new RuntimeException("Failed to store file: " + fileName, e);
        }
    }

    @Override
    public InputStream retrieve(String storagePath) {
        try {
            Path fullPath = resolve(storagePath);
            if (!Files.exists(fullPath)) {
                logger.warn("Fichier absent du stockage : {}", storagePath);
                throw new EntityNotFoundException("Fichier introuvable");
            }
            return Files.newInputStream(fullPath);
        } catch (IOException e) {
            logger.error("Failed to retrieve file: {}", storagePath, e);
            throw new RuntimeException("Failed to retrieve file: " + storagePath, e);
        }
    }

    @Override
    public void delete(String storagePath) {
        try {
            Path fullPath = resolve(storagePath);
            if (Files.exists(fullPath)) {
                Files.delete(fullPath);
                logger.info("File deleted successfully: {}", storagePath);
            }
        } catch (IOException e) {
            logger.error("Failed to delete file: {}", storagePath, e);
            throw new RuntimeException("Failed to delete file: " + storagePath, e);
        }
    }

    @Override
    public boolean exists(String storagePath) {
        Path fullPath = resolve(storagePath);
        return Files.exists(fullPath);
    }

    /**
     * Resolves a storage path under the base folder and refuses any path that would leave it
     * (".." segments, absolute paths): the folder and the stored path come from callers.
     */
    Path resolve(String relativePath) {
        Path base = Paths.get(basePath).toAbsolutePath().normalize();
        Path target = base.resolve(relativePath).normalize();
        if (!target.startsWith(base) || target.equals(base)) {
            throw new IllegalArgumentException("Chemin de stockage refusé");
        }
        return target;
    }

    private String buildPath(String orgId, String folder, String fileName) {
        return String.format("%s/%s/%s", orgId, folder, fileName);
    }

    private String sanitizeFileName(String fileName) {
        return fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
