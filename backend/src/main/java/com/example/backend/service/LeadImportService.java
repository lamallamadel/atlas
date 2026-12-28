package com.example.backend.service;

import com.example.backend.dto.LeadImportResponse;
import com.example.backend.dto.LeadImportRow;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.DossierSource;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.ImportJobStatus;
import com.example.backend.entity.enums.MergeStrategy;
import com.example.backend.listingimport.ImportFileReader;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.ImportJobRepository;
import com.example.backend.util.TenantContext;
import com.opencsv.bean.CsvToBean;
import com.opencsv.bean.CsvToBeanBuilder;
import java.io.StringReader;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LeadImportService {

    private final DossierRepository dossierRepository;
    private final ImportJobRepository importJobRepository;
    private final DossierService dossierService;

    public LeadImportService(
            DossierRepository dossierRepository,
            ImportJobRepository importJobRepository,
            DossierService dossierService) {
        this.dossierService = dossierService;
        this.dossierRepository = dossierRepository;
        this.importJobRepository = importJobRepository;
    }

    @Transactional
    public LeadImportResponse importLeads(MultipartFile file, MergeStrategy mergeStrategy) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        // Fichier lu avant d'ouvrir la tâche : illisible → 400, rien n'est écrit (lot T4).
        List<LeadImportRow> rows;
        try {
            // CSV d'Excel en français : point-virgule et souvent Windows-1252 (vague 3).
            String text = ImportFileReader.decode(file.getBytes());
            char separator = ImportFileReader.separatorOf(ImportFileReader.firstLine(text));
            CsvToBean<LeadImportRow> csvToBean =
                    new CsvToBeanBuilder<LeadImportRow>(new StringReader(text))
                            .withType(LeadImportRow.class)
                            .withSeparator(separator)
                            .withIgnoreLeadingWhiteSpace(true)
                            .withIgnoreEmptyLine(true)
                            .build();
            rows = csvToBean.parse();
        } catch (java.io.IOException | RuntimeException e) {
            throw new IllegalArgumentException(
                    "Fichier CSV illisible (en-tête attendu : name,phone,email,source,"
                            + "lead_source,notes,score)");
        }

        ImportJobEntity importJob = new ImportJobEntity();
        importJob.setOrgId(orgId);
        importJob.setFilename(file.getOriginalFilename());
        importJob.setStatus(ImportJobStatus.IN_PROGRESS);
        importJob = importJobRepository.save(importJob);

        LeadImportResponse response = new LeadImportResponse();
        response.setImportJobId(importJob.getId());

        try {
            int totalRows = rows.size();
            int successCount = 0;
            int errorCount = 0;
            int skippedCount = 0;
            StringBuilder errorReport = new StringBuilder();

            for (int i = 0; i < rows.size(); i++) {
                LeadImportRow row = rows.get(i);
                int rowNumber = i + 2;

                try {
                    if (!validateRow(row, rowNumber, response)) {
                        errorCount++;
                        errorReport.append(
                                String.format("Row %d: Validation failed - ", rowNumber));
                        errorReport.append(getValidationErrors(row)).append("\n");
                        continue;
                    }

                    List<Dossier> existingDossiers =
                            dossierRepository.findByLeadPhoneAndOrgIdAndStatusNotIn(
                                    row.getPhone(),
                                    orgId,
                                    Arrays.asList(DossierStatus.LOST, DossierStatus.WON));

                    if (!existingDossiers.isEmpty()) {
                        if (mergeStrategy == MergeStrategy.SKIP) {
                            skippedCount++;
                            errorReport.append(
                                    String.format(
                                            "Row %d: Duplicate phone number - skipped\n",
                                            rowNumber));
                            continue;
                        } else if (mergeStrategy == MergeStrategy.OVERWRITE) {
                            Dossier existingDossier = existingDossiers.get(0);
                            updateDossierFromRow(existingDossier, row);
                            dossierRepository.save(existingDossier);
                            dossierService.identityChanged(existingDossier);
                            successCount++;
                            continue;
                        }
                    }

                    createDossierFromRow(row);
                    successCount++;

                } catch (Exception e) {
                    errorCount++;
                    errorReport.append(String.format("Row %d: %s\n", rowNumber, e.getMessage()));
                    response.addValidationError(rowNumber, "general", e.getMessage());
                }
            }

            response.setTotalRows(totalRows);
            response.setSuccessCount(successCount);
            response.setErrorCount(errorCount);
            response.setSkippedCount(skippedCount);

            importJob.setTotalRows(totalRows);
            importJob.setSuccessCount(successCount);
            importJob.setErrorCount(errorCount);
            importJob.setSkippedCount(skippedCount);
            importJob.setErrorReport(errorReport.toString());
            importJob.setStatus(ImportJobStatus.COMPLETED);
            importJobRepository.save(importJob);

        } catch (Exception e) {
            importJob.setStatus(ImportJobStatus.FAILED);
            importJob.setErrorReport("Failed to process file: " + e.getMessage());
            importJobRepository.save(importJob);
            throw new RuntimeException("Failed to import leads: " + e.getMessage(), e);
        }

        return response;
    }

    private boolean validateRow(LeadImportRow row, int rowNumber, LeadImportResponse response) {
        boolean valid = true;

        if (row.getName() == null || row.getName().trim().isEmpty()) {
            response.addValidationError(rowNumber, "name", "Name is required");
            valid = false;
        }

        if (row.getPhone() == null || row.getPhone().trim().isEmpty()) {
            response.addValidationError(rowNumber, "phone", "Phone is required");
            valid = false;
        }

        if (row.getSource() == null || row.getSource().trim().isEmpty()) {
            response.addValidationError(rowNumber, "source", "Source is required");
            valid = false;
        } else {
            try {
                DossierSource.fromValue(row.getSource().toLowerCase());
            } catch (IllegalArgumentException e) {
                response.addValidationError(
                        rowNumber, "source", "Invalid source value: " + row.getSource());
                valid = false;
            }
        }

        valid &= fits(row.getName(), 255, "name", rowNumber, response);
        valid &= fits(row.getPhone(), 50, "phone", rowNumber, response);
        valid &= fits(row.getEmail(), 255, "email", rowNumber, response);
        valid &= fits(row.getLeadSource(), 100, "lead_source", rowNumber, response);

        if (row.getScore() != null && !row.getScore().trim().isEmpty()) {
            try {
                int score = Integer.parseInt(row.getScore());
                if (score < 0 || score > 100) {
                    response.addValidationError(
                            rowNumber, "score", "Score must be between 0 and 100");
                    valid = false;
                }
            } catch (NumberFormatException e) {
                response.addValidationError(rowNumber, "score", "Score must be a valid number");
                valid = false;
            }
        }

        return valid;
    }

    private static boolean fits(
            String value, int max, String field, int rowNumber, LeadImportResponse response) {
        if (value != null && value.trim().length() > max) {
            response.addValidationError(
                    rowNumber, field, field + " : " + max + " caractères au plus");
            return false;
        }
        return true;
    }

    private String getValidationErrors(LeadImportRow row) {
        StringBuilder errors = new StringBuilder();
        if (row.getName() == null || row.getName().trim().isEmpty()) {
            errors.append("Name is required. ");
        }
        if (row.getPhone() == null || row.getPhone().trim().isEmpty()) {
            errors.append("Phone is required. ");
        }
        if (row.getSource() == null || row.getSource().trim().isEmpty()) {
            errors.append("Source is required. ");
        }
        return errors.toString().trim();
    }

    /**
     * Un lead importé passe par la création ordinaire (lot T4) : état initial du workflow,
     * attribution à qui importe, langue, historique, indexation. Avant, le dossier était écrit
     * directement, sans code de statut ni historique.
     */
    private void createDossierFromRow(LeadImportRow row) {
        com.example.backend.dto.DossierCreateRequest request =
                new com.example.backend.dto.DossierCreateRequest();
        request.setLeadName(row.getName().trim());
        request.setLeadPhone(row.getPhone().trim());
        request.setSource(DossierSource.fromValue(row.getSource().trim().toLowerCase()));
        request.setLeadSource(blankToNull(row.getLeadSource()));
        request.setNotes(blankToNull(row.getNotes()));
        Long id = dossierService.create(request).getId();
        // E-mail et score du fichier : absents de la création ordinaire, posés ensuite (le score
        // importé reste celui du fichier, comme avant).
        String email = blankToNull(row.getEmail());
        String score = blankToNull(row.getScore());
        if (email != null || score != null) {
            Dossier dossier = dossierRepository.findById(id).orElseThrow();
            dossier.setLeadEmail(email);
            if (score != null) {
                dossier.setScore(Integer.parseInt(score));
            }
            dossierRepository.save(dossier);
            dossierService.identityChanged(dossier);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /** Une cellule vide du fichier n'efface jamais une valeur (SF-31, EX-QDD-003). */
    private void updateDossierFromRow(Dossier dossier, LeadImportRow row) {
        if (blankToNull(row.getName()) != null) {
            dossier.setLeadName(row.getName().trim());
        }
        if (blankToNull(row.getEmail()) != null) {
            dossier.setLeadEmail(row.getEmail().trim());
        }
        dossier.setSource(DossierSource.fromValue(row.getSource().toLowerCase()));
        if (blankToNull(row.getLeadSource()) != null) {
            dossier.setLeadSource(row.getLeadSource().trim());
        }
        if (blankToNull(row.getNotes()) != null) {
            dossier.setNotes(row.getNotes().trim());
        }

        if (row.getScore() != null && !row.getScore().trim().isEmpty()) {
            try {
                dossier.setScore(Integer.parseInt(row.getScore()));
            } catch (NumberFormatException ignored) {
            }
        }

        dossier.setUpdatedAt(LocalDateTime.now());
    }
}
