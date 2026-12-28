package com.example.backend.controller;

import com.example.backend.dto.ImportJobMapper;
import com.example.backend.dto.ImportJobResponse;
import com.example.backend.dto.LeadImportResponse;
import com.example.backend.entity.ImportJobEntity;
import com.example.backend.entity.enums.MergeStrategy;
import com.example.backend.exception.ErrorResponse;
import com.example.backend.repository.ImportJobRepository;
import com.example.backend.service.LeadImportService;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/leads")
@Tag(name = "Lead Import", description = "API for importing leads from CSV files")
public class LeadImportController {

    private final LeadImportService leadImportService;
    private final ImportJobRepository importJobRepository;
    private final ImportJobMapper importJobMapper;
    private final com.example.backend.listingimport.LeadFileImportService fileImport;

    public LeadImportController(
            LeadImportService leadImportService,
            ImportJobRepository importJobRepository,
            ImportJobMapper importJobMapper,
            com.example.backend.listingimport.LeadFileImportService fileImport) {
        this.leadImportService = leadImportService;
        this.importJobRepository = importJobRepository;
        this.importJobMapper = importJobMapper;
        this.fileImport = fileImport;
    }

    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(
            summary =
                    "Lire un fichier Excel ou CSV de leads et proposer les colonnes (rien n'est"
                            + " écrit)")
    public com.example.backend.listingimport.ListingImportPreview preview(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet) {
        return fileImport.preview(
                file.getOriginalFilename(),
                com.example.backend.listingimport.ListingImportController.bytes(file),
                sheet);
    }

    @PostMapping(value = "/import/simulate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(
            summary = "Simuler l'import de leads : ce qui serait créé, complété, ignoré, refusé",
            description =
                    "Mêmes contrôles que l'import, rien n'est écrit (SF-31). duplicates : COMPLETE"
                            + " (défaut), IGNORE ou REPLACE (administrateur).")
    public com.example.backend.listingimport.ImportReport simulate(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "rowModes", required = false) String rowModes,
            @RequestParam(value = "corrections", required = false) String corrections,
            @RequestParam(value = "consentOrigin", required = false) String consentOrigin,
            @RequestParam(value = "consentChannels", required = false) String consentChannels,
            @RequestParam(value = "consentType", required = false) String consentType,
            @RequestParam(value = "caseType", required = false) String caseType) {
        return fileImport.simulate(
                file.getOriginalFilename(),
                com.example.backend.listingimport.ListingImportController.bytes(file),
                sheet,
                com.example.backend.listingimport.ListingImportController.fieldMap(mapping),
                com.example.backend.listingimport.GuidedImport.choices(
                        duplicates,
                        rowModes,
                        corrections,
                        consentOrigin,
                        consentChannels,
                        consentType,
                        null),
                blankToNull(caseType));
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Operation(
            summary = "Import leads from CSV",
            description =
                    "Uploads a CSV file to import leads with duplicate detection and merge strategy")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Import completed successfully",
                        content =
                                @Content(
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                LeadImportResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid file or data",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
                @ApiResponse(
                        responseCode = "500",
                        description = "Import failed",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<?> importLeads(
            @Parameter(description = "CSV file containing leads", required = true)
                    @RequestParam("file")
                    MultipartFile file,
            @Parameter(
                            description =
                                    "Merge strategy for duplicates: SKIP, OVERWRITE, or CREATE_NEW",
                            schema = @Schema(defaultValue = "SKIP"))
                    @RequestParam(value = "mergeStrategy", defaultValue = "SKIP")
                    MergeStrategy mergeStrategy,
            @Parameter(
                            description =
                                    "Correspondance des colonnes (SF-31) : avec elle, le fichier"
                                            + " Excel ou CSV suit le parcours simulé et la réponse"
                                            + " est le bilan en quatre compteurs.")
                    @RequestParam(value = "mapping", required = false)
                    String mapping,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @Parameter(description = "Sort de chaque ligne annoncé par la simulation (JSON)")
                    @RequestParam(value = "expected", required = false)
                    String expected,
            @Parameter(description = "Choix de l'agent par ligne en doublon : {\"3\":\"IGNORE\"}")
                    @RequestParam(value = "rowModes", required = false)
                    String rowModes,
            @Parameter(description = "Cellules corrigées dans l'aperçu : {\"5\":{\"1\":\"0612…\"}}")
                    @RequestParam(value = "corrections", required = false)
                    String corrections,
            @Parameter(description = "Accord déclaré pour tout le fichier : son origine")
                    @RequestParam(value = "consentOrigin", required = false)
                    String consentOrigin,
            @Parameter(description = "Canaux de l'accord déclaré : EMAIL,SMS,PHONE,WHATSAPP")
                    @RequestParam(value = "consentChannels", required = false)
                    String consentChannels,
            @Parameter(description = "Usage de l'accord déclaré : TRANSACTIONNEL ou MARKETING")
                    @RequestParam(value = "consentType", required = false)
                    String consentType,
            @Parameter(description = "Import de dossiers : type des dossiers créés (SF-03)")
                    @RequestParam(value = "caseType", required = false)
                    String caseType) {
        if (mapping != null) {
            return ResponseEntity.ok(
                    fileImport.importLeads(
                            file.getOriginalFilename(),
                            com.example.backend.listingimport.ListingImportController.bytes(file),
                            sheet,
                            com.example.backend.listingimport.ListingImportController.fieldMap(
                                    mapping),
                            com.example.backend.listingimport.GuidedImport.choices(
                                    duplicates,
                                    rowModes,
                                    corrections,
                                    consentOrigin,
                                    consentChannels,
                                    consentType,
                                    expected),
                            blankToNull(caseType)));
        }

        if (file.isEmpty()) {
            throw new IllegalArgumentException("File is empty");
        }

        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".csv")) {
            throw new IllegalArgumentException("File must be a CSV file");
        }

        LeadImportResponse response = leadImportService.importLeads(file, mergeStrategy);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/import/history")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Get import history",
            description = "Retrieves the history of all import jobs for the current organization")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Import history retrieved successfully",
                        content =
                                @Content(
                                        schema = @Schema(implementation = ImportJobResponse.class)))
            })
    public ResponseEntity<List<ImportJobResponse>> getImportHistory() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        List<ImportJobEntity> jobs = importJobRepository.findByOrgIdOrderByCreatedAtDesc(orgId);
        List<ImportJobResponse> responses =
                jobs.stream().map(importJobMapper::toResponse).collect(Collectors.toList());

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/import/history/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Get import job details",
            description = "Retrieves detailed information about a specific import job")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Import job found",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = ImportJobResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Import job not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<ImportJobResponse> getImportJobById(
            @Parameter(description = "ID of the import job", required = true) @PathVariable
                    Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        ImportJobEntity job =
                importJobRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Import job not found with id: " + id));

        if (!orgId.equals(job.getOrgId())) {
            throw new EntityNotFoundException("Import job not found with id: " + id);
        }

        return ResponseEntity.ok(importJobMapper.toResponse(job));
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }
}
