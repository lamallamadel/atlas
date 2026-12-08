package com.example.backend.controller;

import com.example.backend.dto.CreateProgramRequest;
import com.example.backend.dto.RealEstateProgramDto;
import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.service.RealEstateProgramService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.PatchMapping;

@RequiresFeature(Feature.MODULE_NEUF)
@RestController
@RequestMapping("/api/v1/programs")
@Tag(name = "Real Estate Programs", description = "API for managing new real estate developments")
public class RealEstateProgramController {

    private final RealEstateProgramService programService;

    private final com.example.backend.neuf.ProgramPublicService stats;

    public RealEstateProgramController(
            RealEstateProgramService programService,
            com.example.backend.neuf.ProgramPublicService stats) {
        this.programService = programService;
        this.stats = stats;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Create a new real estate program")
    public ResponseEntity<RealEstateProgramDto> createProgram(
            @Valid @RequestBody CreateProgramRequest request) {
        RealEstateProgramDto program = programService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(program);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "List all programs for the organization")
    public ResponseEntity<List<RealEstateProgramDto>> listPrograms() {
        return ResponseEntity.ok(programService.listAll());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Get a specific program by ID")
    public ResponseEntity<RealEstateProgramDto> getProgram(@PathVariable Long id) {
        return ResponseEntity.ok(programService.getById(id));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Update a program (description, place, delivery, 3D tour)")
    public ResponseEntity<RealEstateProgramDto> updateProgram(
            @PathVariable Long id, @RequestBody java.util.Map<String, Object> changes) {
        return ResponseEntity.ok(programService.update(id, changes));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Publish the program on the portal (online reservation open)")
    public ResponseEntity<RealEstateProgramDto> publish(@PathVariable Long id) {
        return ResponseEntity.ok(programService.setPublished(id, true));
    }

    @PostMapping("/{id}/unpublish")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Take the program off the portal")
    public ResponseEntity<RealEstateProgramDto> unpublish(@PathVariable Long id) {
        return ResponseEntity.ok(programService.setPublished(id, false));
    }

    @GetMapping("/{id}/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Program statistics: views, reservations, sales")
    public ResponseEntity<com.example.backend.neuf.ProgramPublicService.ProgramStats> stats(
            @PathVariable Long id) {
        return ResponseEntity.ok(stats.stats(id));
    }
}
