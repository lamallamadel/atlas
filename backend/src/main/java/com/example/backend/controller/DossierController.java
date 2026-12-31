package com.example.backend.controller;

import com.example.backend.config.Deprecated;
import com.example.backend.dto.BulkOperationResponse;
import com.example.backend.dto.DossierBulkAssignRequest;
import com.example.backend.dto.DossierCreateRequest;
import com.example.backend.dto.DossierFacetsResponse;
import com.example.backend.dto.DossierFilterRequest;
import com.example.backend.dto.DossierLeadPatchRequest;
import com.example.backend.dto.DossierResponse;
import com.example.backend.dto.DossierStatusHistoryResponse;
import com.example.backend.dto.DossierStatusPatchRequest;
import com.example.backend.dto.DossierTransitionsResponse;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.exception.ErrorResponse;
import com.example.backend.service.DossierAdvancedFilterService;
import com.example.backend.service.DossierService;
import com.example.backend.service.DossierStatusCodeValidationService;
import com.example.backend.service.DossierStatusHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dossiers")
@Tag(name = "Dossiers", description = "API for managing dossiers (deprecated, use v2)")
@Deprecated(
        sunsetDate = "2025-12-31",
        deprecationMessage =
                "API v1 is deprecated. Please migrate to /api/v2/dossiers which provides structured"
                        + " responses with nested objects.")
public class DossierController {

    private final DossierService dossierService;
    private final com.example.backend.service.DossierMatchingService dossierMatchingService;
    private final DossierStatusHistoryService statusHistoryService;
    private final DossierStatusCodeValidationService statusCodeValidationService;
    private final DossierAdvancedFilterService advancedFilterService;
    private final com.example.backend.service.DossierAssignmentService dossierAssignmentService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.backend.workflow.approval.StatusChangeApprovalService approvals;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.DossierArchiveService archives;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.DossierFacetService dossierFacetService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.DossierSummaryService dossierSummaryService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.DossierCaseTypeService dossierCaseTypeService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.example.backend.service.DossierMandateSheetService dossierMandateSheetService;

    public DossierController(
            DossierService dossierService,
            com.example.backend.service.DossierMatchingService dossierMatchingService,
            DossierStatusHistoryService statusHistoryService,
            DossierStatusCodeValidationService statusCodeValidationService,
            DossierAdvancedFilterService advancedFilterService,
            com.example.backend.service.DossierAssignmentService dossierAssignmentService) {
        this.dossierAssignmentService = dossierAssignmentService;
        this.dossierService = dossierService;
        this.dossierMatchingService = dossierMatchingService;
        this.statusHistoryService = statusHistoryService;
        this.statusCodeValidationService = statusCodeValidationService;
        this.advancedFilterService = advancedFilterService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Create a new dossier",
            description = "Creates a new dossier with the provided details")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "201",
                        description = "Dossier created successfully",
                        content =
                                @Content(schema = @Schema(implementation = DossierResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Related resource not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<DossierResponse> create(
            @Valid @RequestBody DossierCreateRequest request) {
        Long existingOpenDossierId = null;
        if (request.getInitialParty() != null && request.getInitialParty().getPhone() != null) {
            var duplicates =
                    dossierService.checkForDuplicates(request.getInitialParty().getPhone());
            if (!duplicates.isEmpty()) {
                existingOpenDossierId = duplicates.get(0).getId();
            }
        }

        // Let GlobalExceptionHandler standardize all error responses as RFC 7807
        // ProblemDetail.
        DossierResponse response = dossierService.create(request);
        response.setExistingOpenDossierId(existingOpenDossierId);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id:\\d+}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Get dossier by ID", description = "Retrieves a single dossier by its ID")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Dossier found",
                        content =
                                @Content(schema = @Schema(implementation = DossierResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<DossierResponse> getById(
            @Parameter(description = "ID of the dossier to retrieve", required = true) @PathVariable
                    Long id) {
        DossierResponse response = dossierService.getById(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id:\\d+}/match-off-market")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Match Off-Market",
            description = "Target off-market properties for this dossier")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Matches found",
                        content =
                                @Content(
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                com.example.backend.brain.dto
                                                                        .MatchResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<com.example.backend.brain.dto.MatchResponse> matchOffMarket(
            @Parameter(description = "ID of the dossier", required = true) @PathVariable Long id) {
        com.example.backend.brain.dto.MatchResponse response =
                dossierMatchingService.rawOffMarketMatch(id);
        if (response == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Dossiers ouverts de l'agence de même téléphone ou de même e-mail (SF-31, EX-QDD-011 et 012) ;
     * 204 s'il n'y en a aucun. {@code leadPhone} reste accepté pour les anciens appels.
     */
    @GetMapping("/check-duplicates")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    public ResponseEntity<List<DossierResponse>> checkDuplicates(
            @RequestParam(value = "phone", required = false) String phone,
            @RequestParam(value = "leadPhone", required = false) String leadPhone,
            @RequestParam(value = "email", required = false) String email,
            @RequestParam(value = "excludeId", required = false) Long excludeId) {
        var duplicates =
                dossierService.checkForDuplicates(
                        phone != null ? phone : leadPhone, email, excludeId);
        if (duplicates == null || duplicates.isEmpty()) {
            return ResponseEntity.noContent().build(); // 204
        }
        return ResponseEntity.ok(duplicates); // 200
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "List dossiers",
            description =
                    "Retrieves a paginated list of dossiers with optional filtering. Example: GET"
                            + " /api/v1/dossiers?page=0&size=20&sort=id,desc&status=NEW")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Dossiers retrieved successfully",
                        content = @Content(schema = @Schema(implementation = Page.class)))
            })
    public ResponseEntity<Page<DossierResponse>> list(
            @Parameter(description = "Filter by dossier status") @RequestParam(required = false)
                    DossierStatus status,
            @Parameter(
                            description =
                                    "Étape exacte du type de dossier, ex. CRM_OFFER_RECEIVED"
                                            + " (SF-03 EX-CRM-050)")
                    @RequestParam(required = false)
                    String statusCode,
            @Parameter(description = "Filter by lead phone number") @RequestParam(required = false)
                    String leadPhone,
            @Parameter(description = "Filter by annonce ID") @RequestParam(required = false)
                    Long annonceId,
            @Parameter(description = "Filter by lead source (contains, case-insensitive)")
                    @RequestParam(required = false)
                    String leadSource,
            @Parameter(description = "Search in lead name or phone (contains, case-insensitive)")
                    @RequestParam(required = false)
                    String q,
            @Parameter(
                            description =
                                    "Agent : me (mes dossiers), unassigned (à attribuer) ou un"
                                            + " identifiant d'utilisateur")
                    @RequestParam(required = false)
                    String assignee,
            @Parameter(description = "Type de dossier, ex. CRM_LEAD_B2B_DEMO")
                    @RequestParam(required = false)
                    String caseType,
            @Parameter(description = "Page number (0-indexed)") @RequestParam(defaultValue = "0")
                    int page,
            @Parameter(description = "Page size (min=1, default=20)", example = "20")
                    @RequestParam(defaultValue = "20")
                    int size,
            @Parameter(
                            description =
                                    "Sort criteria in format: property(,asc|desc). Default sort"
                                            + " order is ascending. Multiple sort criteria are"
                                            + " supported.")
                    @RequestParam(defaultValue = "id,asc")
                    String sort) {

        if (page < 0) {
            throw new IllegalArgumentException("Page number must be at least 0");
        }
        if (size < 1) {
            throw new IllegalArgumentException("Page size must be at least 1");
        }

        Pageable pageable = createPageable(page, size, sort);
        Page<DossierResponse> response =
                dossierService.list(
                        status,
                        statusCode,
                        leadPhone,
                        annonceId,
                        leadSource,
                        q,
                        assignee,
                        caseType,
                        pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/facets")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Compteurs de la liste des dossiers",
            description =
                    "Nombre de dossiers par type et par étape pour les filtres en cours, sur les"
                            + " dossiers que l'utilisateur a le droit de voir (SF-03 EX-CRM-049"
                            + " et 050). Avec caseType, renvoie aussi les étapes du type dans"
                            + " l'ordre de son workflow.")
    public ResponseEntity<DossierFacetsResponse> facets(
            @RequestParam(required = false) String leadPhone,
            @RequestParam(required = false) Long annonceId,
            @RequestParam(required = false) String leadSource,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String assignee,
            @RequestParam(required = false) String caseType) {
        return ResponseEntity.ok(
                dossierFacetService.facets(
                        leadPhone, annonceId, leadSource, q, assignee, caseType));
    }

    @GetMapping("/summaries")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Résumé par type des dossiers d'une page",
            description =
                    "Pour chaque dossier demandé que l'utilisateur a le droit de voir : la"
                            + " recherche ou le bien confié, le chiffre clé du type et la"
                            + " prochaine échéance (SF-03 EX-CRM-051). Un dossier hors de sa"
                            + " portée n'a pas d'entrée. 400 sans identifiant ou au-delà de"
                            + " 100.")
    public ResponseEntity<java.util.List<com.example.backend.dto.DossierSummaryResponse>> summaries(
            @RequestParam java.util.List<Long> ids) {
        return ResponseEntity.ok(dossierSummaryService.summaries(ids));
    }

    /** Corps de {@code POST /{id}/assign} : agent cible, ou {@code null} pour « à attribuer ». */
    public record AssignRequest(String userId) {}

    /** Corps de {@code POST /bulk-reassign}. */
    public record BulkReassignRequest(
            @jakarta.validation.constraints.NotEmpty java.util.List<Long> ids, String userId) {}

    @PostMapping("/{id}/claim")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO', 'MANAGER')")
    @Operation(
            summary = "Take an unassigned dossier",
            description =
                    "L'utilisateur connecté prend un dossier à attribuer ; 409 s'il est déjà suivi")
    public ResponseEntity<DossierResponse> claim(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(dossierAssignmentService.claim(id));
        } catch (jakarta.persistence.EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    @Operation(
            summary = "Reassign a dossier",
            description =
                    "Manager ou admin. userId = membre de l'agence, ou null pour remettre le"
                            + " dossier à attribuer")
    public ResponseEntity<DossierResponse> assign(
            @PathVariable Long id, @RequestBody AssignRequest request) {
        try {
            return ResponseEntity.ok(dossierAssignmentService.assign(id, request.userId()));
        } catch (jakarta.persistence.EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/bulk-reassign")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    @Operation(
            summary = "Reassign several dossiers",
            description =
                    "Manager ou admin. À ne pas confondre avec bulk-assign, qui change le statut")
    public ResponseEntity<com.example.backend.dto.BulkOperationResponse> bulkReassign(
            @Valid @RequestBody BulkReassignRequest request) {
        return ResponseEntity.ok(
                dossierAssignmentService.bulkAssign(request.ids(), request.userId()));
    }

    @GetMapping("/{id}/transitions")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Available status transitions",
            description =
                    "Statut courant et transitions permises par le workflow du type de dossier,"
                            + " avec ce que chacune exige (ADR 0004)")
    public ResponseEntity<DossierTransitionsResponse> transitions(@PathVariable Long id) {
        return ResponseEntity.ok(dossierService.transitions(id));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Update dossier status",
            description = "Updates the status of an existing dossier")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Dossier status updated successfully",
                        content =
                                @Content(schema = @Schema(implementation = DossierResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<?> patchStatus(
            @Parameter(description = "ID of the dossier to update", required = true) @PathVariable
                    Long id,
            @Valid @RequestBody DossierStatusPatchRequest request) {
        dossierService.refuseWonWithoutSale(id, request);
        // Passage soumis à la validation d'un manager : demande en attente (202), rien ne bouge.
        var pending =
                approvals == null
                        ? java.util.Optional.<Object>empty()
                        : approvals.requestIfNeeded(id, request).map(Object.class::cast);
        if (pending.isPresent()) {
            return ResponseEntity.accepted().body(pending.get());
        }
        DossierResponse response = dossierService.patchStatus(id, request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/lead")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Update dossier lead information",
            description = "Updates the lead name and phone of an existing dossier")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Dossier lead information updated successfully",
                        content =
                                @Content(schema = @Schema(implementation = DossierResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<DossierResponse> patchLead(
            @Parameter(description = "ID of the dossier to update", required = true) @PathVariable
                    Long id,
            @Valid @RequestBody DossierLeadPatchRequest request) {
        DossierResponse response = dossierService.patchLead(id, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id:\\d+}/mandate-sheet")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Fiche d'un dossier de mandat",
            description = "Le bien confié, le mandat et sa diffusion (annonces, visites, offres).")
    public com.example.backend.service.DossierMandateSheetService.Sheet mandateSheet(
            @PathVariable Long id) {
        return dossierMandateSheetService.sheet(id);
    }

    public record CaseTypeBody(String caseType) {}

    @PostMapping("/{id:\\d+}/case-type")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Préciser le projet d'un dossier Prospect",
            description =
                    "Le dossier devient un dossier d'achat (CRM_LEAD_BUY) ou de location"
                            + " (CRM_LEAD_RENT), à la même étape. Tout autre changement de type"
                            + " est refusé.")
    public DossierResponse specifyCaseType(@PathVariable Long id, @RequestBody CaseTypeBody body) {
        return dossierCaseTypeService.specify(id, body == null ? null : body.caseType());
    }

    public record NotesBody(
            @jakarta.validation.constraints.Size(
                            max = 10_000,
                            message = "10 000 caractères au plus")
                    String notes) {}

    @PatchMapping("/{id}/notes")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Notes du dossier (vide : effacées)")
    public DossierResponse updateNotes(@PathVariable Long id, @Valid @RequestBody NotesBody body) {
        return dossierService.updateNotes(id, body.notes());
    }

    @GetMapping("/{id}/status-history")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Get dossier status history",
            description =
                    "Retrieves the status transition history for a specific dossier. Example: GET"
                            + " /api/v1/dossiers/123/status-history?page=0&size=20&sort=transitionedAt,desc")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Status history retrieved successfully",
                        content = @Content(schema = @Schema(implementation = Page.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<Page<DossierStatusHistoryResponse>> getStatusHistory(
            @Parameter(description = "ID of the dossier", required = true) @PathVariable Long id,
            @Parameter(description = "Page number (0-indexed)") @RequestParam(defaultValue = "0")
                    int page,
            @Parameter(description = "Page size (min=1, default=20)", example = "20")
                    @RequestParam(defaultValue = "20")
                    int size,
            @Parameter(
                            description =
                                    "Sort criteria in format: property(,asc|desc). Default sort"
                                            + " order is descending by transitionedAt.")
                    @RequestParam(defaultValue = "transitionedAt,desc")
                    String sort) {
        Pageable pageable = createPageable(page, size, sort);
        Page<DossierStatusHistoryResponse> history =
                statusHistoryService.getStatusHistory(id, pageable);
        return ResponseEntity.ok(history);
    }

    @PostMapping("/bulk-assign")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Bulk assign dossier status",
            description = "Updates the status of multiple dossiers with validation")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Bulk assign completed",
                        content =
                                @Content(
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                BulkOperationResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
            })
    public ResponseEntity<BulkOperationResponse> bulkAssign(
            @Valid @RequestBody DossierBulkAssignRequest request) {
        BulkOperationResponse response = dossierService.bulkAssign(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/archived")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List the archived dossiers", description = "Latest first, 200 at most")
    public java.util.List<com.example.backend.service.DossierArchiveService.ArchivedDossier>
            archived() {
        return archives.list();
    }

    /** Route de l'écran : un serveur d'avant V237, où DELETE effaçait, ne la connaît pas. */
    @PostMapping("/{id:\\d+}/archive")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Archive a dossier", description = "Same as DELETE: nothing is erased")
    public ResponseEntity<Void> archive(@PathVariable Long id) {
        dossierService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id:\\d+}/restore")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Restore an archived dossier")
    public ResponseEntity<Void> restore(@PathVariable Long id) {
        archives.restore(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id:\\d+}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Archive a dossier",
            description =
                    "Archives a dossier: hidden everywhere, nothing erased, can be restored (Admin"
                            + " only)")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "204",
                        description = "Dossier deleted successfully",
                        content = @Content),
                @ApiResponse(
                        responseCode = "404",
                        description = "Dossier not found",
                        content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
                @ApiResponse(
                        responseCode = "403",
                        description = "Forbidden - Admin role required",
                        content = @Content)
            })
    public ResponseEntity<Void> delete(
            @Parameter(description = "ID of the dossier to delete", required = true) @PathVariable
                    Long id) {
        dossierService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/allowed-status-codes")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Get allowed status codes for a case type",
            description =
                    "Retrieves the list of valid status codes for a specific case type based on"
                            + " workflow definitions")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Status codes retrieved successfully",
                        content = @Content(schema = @Schema(implementation = List.class)))
            })
    public ResponseEntity<List<String>> getAllowedStatusCodes(
            @Parameter(
                            description =
                                    "Case type code (optional, returns all active status codes if"
                                            + " not specified)")
                    @RequestParam(required = false)
                    String caseType) {
        List<String> allowedStatusCodes =
                statusCodeValidationService.getAllowedStatusCodesForCaseType(caseType);
        return ResponseEntity.ok(allowedStatusCodes);
    }

    @PostMapping("/advanced-filter")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Advanced filter dossiers",
            description =
                    "Filters dossiers using advanced query builder with AND/OR logic and multiple"
                            + " operators")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Dossiers filtered successfully",
                        content = @Content(schema = @Schema(implementation = Page.class)))
            })
    public ResponseEntity<Page<DossierResponse>> advancedFilter(
            @Valid @RequestBody DossierFilterRequest filterRequest) {
        Page<DossierResponse> response = advancedFilterService.filterDossiers(filterRequest);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/advanced-filter/count")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Count dossiers with advanced filters",
            description =
                    "Returns the count of dossiers matching advanced filter criteria in real-time")
    @ApiResponses(
            value = {
                @ApiResponse(responseCode = "200", description = "Count retrieved successfully")
            })
    public ResponseEntity<Long> countAdvancedFilter(
            @Valid @RequestBody DossierFilterRequest filterRequest) {
        Long count = advancedFilterService.countDossiers(filterRequest);
        return ResponseEntity.ok(count);
    }

    private Pageable createPageable(int page, int size, String sort) {
        String[] sortParams = sort.split(",");
        String property = sortParams[0];
        Sort.Direction direction =
                sortParams.length > 1 && sortParams[1].equalsIgnoreCase("desc")
                        ? Sort.Direction.DESC
                        : Sort.Direction.ASC;
        return PageRequest.of(page, size, Sort.by(direction, property));
    }
}
