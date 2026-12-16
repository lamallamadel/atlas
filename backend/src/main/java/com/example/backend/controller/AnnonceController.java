package com.example.backend.controller;

import com.example.backend.brain.BrainClientService;
import com.example.backend.brain.BrainScoringService;
import com.example.backend.brain.dto.DoublonResultDto;
import com.example.backend.brain.dto.DupliAnnonceDto;
import com.example.backend.config.Deprecated;
import com.example.backend.dto.AnnonceBulkUpdateRequest;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.AnnonceResponse;
import com.example.backend.dto.AnnonceUpdateRequest;
import com.example.backend.dto.BulkOperationResponse;
import com.example.backend.dto.CursorPageRequest;
import com.example.backend.dto.CursorPageResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.service.AnnonceService;
import com.example.backend.service.CursorPaginationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityNotFoundException;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/annonces")
@Tag(name = "Annonces", description = "API for managing annonces (deprecated, use v2)")
@Deprecated(
        sunsetDate = "2025-12-31",
        deprecationMessage =
                "API v1 is deprecated. Please migrate to /api/v2/annonces which provides structured responses with nested location, pricing, and audit information.")
public class AnnonceController {

    private final AnnonceService annonceService;
    private final CursorPaginationService cursorPaginationService;
    @Nullable private final BrainScoringService brainScoringService;
    @Nullable private final BrainClientService brainClientService;

    @Nullable
    private final com.example.backend.service.YieldManagementService yieldManagementService;

    @Autowired(required = false)
    @Nullable
    private com.example.backend.geo.GeocodingService geocodingService;

    public AnnonceController(
            AnnonceService annonceService,
            CursorPaginationService cursorPaginationService,
            @Autowired(required = false) @Nullable BrainScoringService brainScoringService,
            @Autowired(required = false) @Nullable BrainClientService brainClientService,
            @Autowired(required = false) @Nullable
                    com.example.backend.service.YieldManagementService yieldManagementService) {
        this.annonceService = annonceService;
        this.cursorPaginationService = cursorPaginationService;
        this.brainScoringService = brainScoringService;
        this.brainClientService = brainClientService;
        this.yieldManagementService = yieldManagementService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Create a new annonce",
            description = "Creates a new annonce with the provided details")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "201",
                        description = "Annonce created successfully",
                        content =
                                @Content(schema = @Schema(implementation = AnnonceResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content)
            })
    public ResponseEntity<AnnonceResponse> create(
            @Valid @RequestBody AnnonceCreateRequest request) {
        AnnonceResponse response = annonceService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Get annonce by ID", description = "Retrieves a single annonce by its ID")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Annonce found",
                        content =
                                @Content(schema = @Schema(implementation = AnnonceResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Annonce not found",
                        content = @Content)
            })
    public ResponseEntity<AnnonceResponse> getById(
            @Parameter(description = "ID of the annonce to retrieve", required = true) @PathVariable
                    Long id) {
        try {
            AnnonceResponse response = annonceService.getById(id);
            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /** Corps de {@code POST /{id}/transitions}. */
    public record AnnonceTransitionRequest(
            @jakarta.validation.constraints.NotBlank String transitionCode,
            String reasonCode,
            @jakarta.validation.constraints.Size(max = 1000) String comment) {}

    /** Corps de {@code POST /{id}/trust/override}. */
    public record TrustOverrideRequest(
            @jakarta.validation.constraints.NotBlank
                    @jakarta.validation.constraints.Size(max = 1000)
                    String reason) {}

    @GetMapping("/{id}/publication")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Publication state",
            description =
                    "Score de qualité, éléments manquants, signaux de doublon et de fraude, et"
                            + " transitions possibles (publier, suspendre, archiver) avec ce qui"
                            + " les bloque")
    public ResponseEntity<com.example.backend.dto.AnnoncePublicationResponse> getPublication(
            @PathVariable Long id) {
        try {
            return ResponseEntity.ok(annonceService.getPublication(id));
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/transitions")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Change publication status",
            description =
                    "ANN_T_PUBLISH, ANN_T_SUSPEND (reasonCode obligatoire) ou ANN_T_ARCHIVE. 409 si"
                            + " la transition n'existe pas depuis le statut courant, 400 si elle"
                            + " est bloquée")
    public ResponseEntity<AnnonceResponse> applyTransition(
            @PathVariable Long id, @Valid @RequestBody AnnonceTransitionRequest request) {
        try {
            return ResponseEntity.ok(
                    annonceService.applyTransition(
                            id, request.transitionCode(), request.reasonCode(), request.comment()));
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/{id}/trust/override")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    @Operation(
            summary = "Manager override of duplicate/fraud signals",
            description =
                    "Autorise la publication malgré un doublon certain ou une fraude signalés, avec"
                            + " une raison. Tracé sur l'annonce et dans l'audit")
    public ResponseEntity<com.example.backend.dto.AnnoncePublicationResponse> overrideTrust(
            @PathVariable Long id, @Valid @RequestBody TrustOverrideRequest request) {
        try {
            return ResponseEntity.ok(annonceService.overrideTrust(id, request.reason()));
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Update an annonce",
            description = "Updates an existing annonce with the provided details")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Annonce updated successfully",
                        content =
                                @Content(schema = @Schema(implementation = AnnonceResponse.class))),
                @ApiResponse(
                        responseCode = "404",
                        description = "Annonce not found",
                        content = @Content),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content)
            })
    public ResponseEntity<AnnonceResponse> update(
            @Parameter(description = "ID of the annonce to update", required = true) @PathVariable
                    Long id,
            @Valid @RequestBody AnnonceUpdateRequest request) {
        try {
            AnnonceResponse response = annonceService.update(id, request);
            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "List annonces",
            description = "Retrieves a paginated list of annonces with optional filtering")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Annonces retrieved successfully",
                        content = @Content(schema = @Schema(implementation = Page.class)))
            })
    public ResponseEntity<Page<AnnonceResponse>> list(
            @Parameter(description = "Filter by annonce status") @RequestParam(required = false)
                    AnnonceStatus status,
            @Parameter(
                            description =
                                    "Search query to filter annonces by title, description, category, or city")
                    @RequestParam(required = false)
                    String q,
            @Parameter(description = "Filter by city") @RequestParam(required = false) String city,
            @Parameter(description = "Filter by type") @RequestParam(required = false) String type,
            @Parameter(description = "Filter by category (APARTMENT, VILLA…)")
                    @RequestParam(required = false)
                    String category,
            @Parameter(description = "Minimum number of rooms") @RequestParam(required = false)
                    Integer roomsMin,
            @Parameter(description = "Minimum price") @RequestParam(required = false)
                    java.math.BigDecimal priceMin,
            @Parameter(description = "Maximum price") @RequestParam(required = false)
                    java.math.BigDecimal priceMax,
            @Parameter(
                            description =
                                    "Only listings flagged as duplicate or fraud, not yet reviewed")
                    @RequestParam(defaultValue = "false")
                    boolean toCheck,
            @Parameter(description = "Page number (0-indexed)") @RequestParam(defaultValue = "0")
                    int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(
                            description =
                                    "Sort criteria in format: property(,asc|desc). Default sort order is ascending. Multiple sort criteria are supported.")
                    @RequestParam(defaultValue = "id,asc")
                    String sort) {

        Pageable pageable = createPageable(page, size, sort);
        boolean refined =
                (category != null && !category.isBlank())
                        || roomsMin != null
                        || priceMin != null
                        || priceMax != null
                        || toCheck;
        Page<AnnonceResponse> response =
                refined
                        ? annonceService.list(
                                status, q, city, type, category, roomsMin, priceMin, priceMax,
                                toCheck, pageable)
                        : annonceService.list(status, q, city, type, pageable);
        return ResponseEntity.ok(response);
    }

    public record GeocodeRequest(
            @jakarta.validation.constraints.Size(max = 500) String address,
            @jakarta.validation.constraints.Size(max = 255) String city) {}

    @PostMapping("/geocode")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Find map points for an address",
            description =
                    "Candidats OpenStreetMap pour une adresse (Maroc). Rien n'est enregistré :"
                            + " l'agent choisit un point et le sauve avec l'annonce. 503 si le"
                            + " service est indisponible")
    public List<com.example.backend.geo.NominatimClient.Candidate> geocode(
            @Valid @RequestBody GeocodeRequest request) {
        if (geocodingService == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "GEOCODING_UNAVAILABLE");
        }
        return geocodingService.search(request.address(), request.city());
    }

    @GetMapping("/cities")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Get distinct cities",
            description = "Retrieves a list of distinct cities from all annonces")
    @ApiResponses(
            value = {
                @ApiResponse(responseCode = "200", description = "Cities retrieved successfully")
            })
    public ResponseEntity<List<String>> getDistinctCities() {
        List<String> cities = annonceService.getDistinctCities();
        return ResponseEntity.ok(cities);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Delete an annonce",
            description = "Deletes an annonce by its ID (Admin only)")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "204",
                        description = "Annonce deleted successfully",
                        content = @Content),
                @ApiResponse(
                        responseCode = "404",
                        description = "Annonce not found",
                        content = @Content),
                @ApiResponse(
                        responseCode = "403",
                        description = "Forbidden - Admin role required",
                        content = @Content)
            })
    public ResponseEntity<Void> delete(
            @Parameter(description = "ID of the annonce to delete", required = true) @PathVariable
                    Long id) {
        try {
            annonceService.delete(id);
            return ResponseEntity.noContent().build();
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/bulk-update")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Bulk update annonces",
            description = "Updates multiple annonces with the provided changes")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Bulk update completed",
                        content =
                                @Content(
                                        schema =
                                                @Schema(
                                                        implementation =
                                                                BulkOperationResponse.class))),
                @ApiResponse(
                        responseCode = "400",
                        description = "Invalid request data",
                        content = @Content)
            })
    public ResponseEntity<BulkOperationResponse> bulkUpdate(
            @Valid @RequestBody AnnonceBulkUpdateRequest request) {
        BulkOperationResponse response = annonceService.bulkUpdate(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/cursor")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "List annonces with cursor pagination",
            description =
                    "Retrieves annonces using cursor-based pagination for better performance on large datasets")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Annonces retrieved successfully",
                        content =
                                @Content(
                                        schema =
                                                @Schema(implementation = CursorPageResponse.class)))
            })
    public ResponseEntity<CursorPageResponse<Annonce>> listWithCursor(
            @Parameter(description = "Cursor from previous page") @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "Number of items per page") @RequestParam(defaultValue = "20")
                    Integer limit,
            @Parameter(description = "Sort direction") @RequestParam(defaultValue = "DESC")
                    Sort.Direction direction,
            @Parameter(description = "Field to sort by") @RequestParam(defaultValue = "id")
                    String sortField) {

        CursorPageRequest pageRequest = new CursorPageRequest(cursor, limit, direction, sortField);
        CursorPageResponse<Annonce> response =
                cursorPaginationService.findWithCursor(Annonce.class, pageRequest, null);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/score")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Trigger AI scoring",
            description = "Triggers asynchronous AI quality scoring for an annonce")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "202",
                        description = "Scoring triggered (asynchronous)",
                        content = @Content),
                @ApiResponse(
                        responseCode = "404",
                        description = "Annonce not found",
                        content = @Content)
            })
    public ResponseEntity<Void> triggerScore(@PathVariable Long id) {
        try {
            annonceService.getById(id);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
        if (brainScoringService != null) {
            brainScoringService.triggerScoringAsync(id);
        }
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/duplicates")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Detect duplicates",
            description = "Detects duplicate annonces using semantic similarity (TF-IDF + cosine)")
    @ApiResponses(
            value = {
                @ApiResponse(responseCode = "200", description = "Duplicate detection results")
            })
    public ResponseEntity<List<DoublonResultDto>> detectDuplicates(
            @RequestBody List<Long> annonceIds) {
        if (annonceIds == null || annonceIds.size() < 2) {
            return ResponseEntity.badRequest().build();
        }
        List<DupliAnnonceDto> dtos = annonceService.getDupliDtos(annonceIds);
        if (dtos.size() < 2) {
            return ResponseEntity.ok(List.of());
        }
        List<DoublonResultDto> results =
                brainClientService != null ? brainClientService.detectDuplicates(dtos) : List.of();
        return ResponseEntity.ok(results);
    }

    @PostMapping("/{id}/fraud")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Trigger fraud analysis",
            description = "Triggers asynchronous fraud detection for an annonce")
    @ApiResponses(
            value = {
                @ApiResponse(
                        responseCode = "202",
                        description = "Fraud analysis triggered (asynchronous)",
                        content = @Content),
                @ApiResponse(
                        responseCode = "404",
                        description = "Annonce not found",
                        content = @Content)
            })
    public ResponseEntity<Void> triggerFraud(@PathVariable Long id) {
        try {
            annonceService.getById(id);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
        if (brainScoringService != null) {
            brainScoringService.triggerFraudAsync(id);
        }
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/yield/run")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Trigger Yield Management",
            description =
                    "Manually triggers the yield management evaluation for all active annonces")
    @ApiResponses(
            value = {@ApiResponse(responseCode = "202", description = "Yield evaluation started")})
    public ResponseEntity<Void> triggerYieldManagement() {
        if (yieldManagementService != null) {
            new Thread(yieldManagementService::evaluateYield).start();
        }
        return ResponseEntity.accepted().build();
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
