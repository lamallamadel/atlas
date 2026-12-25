package com.example.backend.controller;

import com.example.backend.aspect.Auditable;
import com.example.backend.dto.*;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.WhatsAppTemplateVersion;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.service.WhatsAppTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/whatsapp/templates")
@Tag(name = "WhatsApp Templates", description = "WhatsApp template management for admins")
public class WhatsAppTemplateController {

    private final WhatsAppTemplateService templateService;

    public WhatsAppTemplateController(WhatsAppTemplateService templateService) {
        this.templateService = templateService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get all templates",
            description = "Returns all WhatsApp templates for the organization")
    public ResponseEntity<List<WhatsAppTemplateResponse>> getAllTemplates(
            @Parameter(description = "Filter by status") @RequestParam(required = false)
                    TemplateStatus status) {

        List<WhatsAppTemplate> templates =
                status != null
                        ? templateService.getTemplatesByStatus(status)
                        : templateService.getAllTemplates();

        List<WhatsAppTemplateResponse> responses = WhatsAppTemplateMapper.toResponseList(templates);
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/active")
    @Operation(
            summary = "Get active templates",
            description = "Returns all active WhatsApp templates")
    public ResponseEntity<List<WhatsAppTemplateResponse>> getActiveTemplates() {
        List<WhatsAppTemplate> templates = templateService.getActiveTemplates();
        List<WhatsAppTemplateResponse> responses = WhatsAppTemplateMapper.toResponseList(templates);
        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get template by ID",
            description = "Returns a single WhatsApp template by its ID")
    public ResponseEntity<WhatsAppTemplateResponse> getTemplateById(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.getTemplateById(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @GetMapping("/by-name")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get template by name and language",
            description = "Returns a template by its name and language code")
    public ResponseEntity<WhatsAppTemplateResponse> getTemplateByNameAndLanguage(
            @Parameter(description = "Template name") @RequestParam String name,
            @Parameter(description = "Language code") @RequestParam String language) {

        WhatsAppTemplate template = templateService.getTemplateByNameAndLanguage(name, language);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "CREATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Create template", description = "Creates a new WhatsApp template")
    public ResponseEntity<WhatsAppTemplateResponse> createTemplate(
            @Parameter(description = "Template data") @Valid @RequestBody
                    WhatsAppTemplateRequest request) {

        WhatsAppTemplate template = WhatsAppTemplateMapper.toEntity(request);
        WhatsAppTemplate created = templateService.createTemplate(template);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(WhatsAppTemplateMapper.toResponse(created));
    }

    public record PrepareRequest(@NotBlank String name) {}

    @PostMapping("/prepare")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "PREPARE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Prepare an Atlas template",
            description = "Creates the missing drafts of a template Atlas uses; sends nothing")
    public ResponseEntity<List<WhatsAppTemplateResponse>> prepareTemplate(
            @Valid @RequestBody PrepareRequest request) {
        return ResponseEntity.ok(
                WhatsAppTemplateMapper.toResponseList(templateService.prepare(request.name())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "UPDATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Update template", description = "Updates an existing WhatsApp template")
    public ResponseEntity<WhatsAppTemplateResponse> updateTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Updated template data") @Valid @RequestBody
                    WhatsAppTemplateRequest request) {

        WhatsAppTemplate template = WhatsAppTemplateMapper.toEntity(request);
        WhatsAppTemplate updated = templateService.updateTemplate(id, template);

        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(updated));
    }

    @PostMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "ACTIVATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Activate template", description = "Activates a WhatsApp template")
    public ResponseEntity<WhatsAppTemplateResponse> activateTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.activateTemplate(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "DEACTIVATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Deactivate template", description = "Deactivates a WhatsApp template")
    public ResponseEntity<WhatsAppTemplateResponse> deactivateTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.deactivateTemplate(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/submit-for-approval")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "SUBMIT_FOR_APPROVAL", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Submit template for approval",
            description = "Submits a template for WhatsApp Business API approval")
    public ResponseEntity<WhatsAppTemplateResponse> submitForApproval(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.submitForApproval(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    // Décision normalement reçue de Meta (webhook ou relevé) : saisie manuelle réservée à la
    // plateforme.
    @Auditable(action = "APPROVE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Approve template",
            description = "Approves a template after WhatsApp Business API approval")
    public ResponseEntity<WhatsAppTemplateResponse> approveTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Approval data") @Valid @RequestBody
                    TemplateApprovalRequest request) {

        WhatsAppTemplate template =
                templateService.approveTemplate(id, request.getWhatsAppTemplateId());
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    // Décision normalement reçue de Meta (webhook ou relevé) : saisie manuelle réservée à la
    // plateforme.
    @Auditable(action = "REJECT", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Reject template", description = "Rejects a template with a reason")
    public ResponseEntity<WhatsAppTemplateResponse> rejectTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Rejection data") @Valid @RequestBody
                    TemplateRejectionRequest request) {

        WhatsAppTemplate template =
                templateService.rejectTemplate(id, request.getRejectionReason());
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "DELETE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Delete template",
            description = "Deletes a WhatsApp template (cannot delete active templates)")
    public ResponseEntity<Void> deleteTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        templateService.deleteTemplate(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/variables")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get template variables",
            description = "Returns all variables for a template")
    public ResponseEntity<List<TemplateVariableResponse>> getTemplateVariables(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        List<TemplateVariableResponse> variables =
                templateService.getTemplateVariables(id).stream()
                        .map(WhatsAppTemplateMapper::toVariableResponse)
                        .toList();

        return ResponseEntity.ok(variables);
    }

    @PostMapping("/{id}/pause")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "PAUSE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Pause template",
            description = "Pauses an approved or active WhatsApp template")
    public ResponseEntity<WhatsAppTemplateResponse> pauseTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.pauseTemplate(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/poll-status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Poll approval status",
            description = "Polls Meta Business API for template approval status")
    public ResponseEntity<WhatsAppTemplateResponse> pollApprovalStatus(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.pollApprovalStatus(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @GetMapping("/search")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Search templates",
            description = "Search and filter templates by various criteria")
    public ResponseEntity<List<WhatsAppTemplateResponse>> searchTemplates(
            @Parameter(description = "Filter by category") @RequestParam(required = false)
                    TemplateCategory category,
            @Parameter(description = "Filter by status") @RequestParam(required = false)
                    TemplateStatus status,
            @Parameter(description = "Filter by language") @RequestParam(required = false)
                    String language,
            @Parameter(description = "Search term") @RequestParam(required = false)
                    String searchTerm) {

        List<WhatsAppTemplate> templates =
                templateService.searchTemplates(category, status, language, searchTerm);
        List<WhatsAppTemplateResponse> responses = WhatsAppTemplateMapper.toResponseList(templates);
        return ResponseEntity.ok(responses);
    }

    @PostMapping("/{id}/versions")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "CREATE_VERSION", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Create new version",
            description = "Creates a new version of the template")
    public ResponseEntity<WhatsAppTemplateResponse> createNewVersion(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Version details") @Valid @RequestBody
                    TemplateVersionRequest request) {

        WhatsAppTemplate template =
                templateService.createNewVersion(id, request.getChangeSummary());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(WhatsAppTemplateMapper.toResponse(template));
    }

    @GetMapping("/{id}/versions")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get template versions",
            description = "Returns all versions of a template")
    public ResponseEntity<List<TemplateVersionResponse>> getTemplateVersions(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        List<WhatsAppTemplateVersion> versions = templateService.getTemplateVersions(id);
        List<TemplateVersionResponse> responses =
                versions.stream().map(WhatsAppTemplateMapper::toVersionResponse).toList();

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{id}/versions/{versionNumber}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Get specific version",
            description = "Returns a specific version of a template")
    public ResponseEntity<TemplateVersionResponse> getTemplateVersion(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Version number") @PathVariable Integer versionNumber) {

        WhatsAppTemplateVersion version = templateService.getTemplateVersion(id, versionNumber);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toVersionResponse(version));
    }

    @PostMapping("/{id}/versions/{versionNumber}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "ACTIVATE_VERSION", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Activate version",
            description = "Activates a specific version of the template")
    public ResponseEntity<WhatsAppTemplateResponse> activateVersion(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Version number") @PathVariable Integer versionNumber) {

        WhatsAppTemplate template = templateService.activateVersion(id, versionNumber);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @PostMapping("/{id}/submit")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "SUBMIT_TO_META", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Submit template to Meta",
            description = "Submits the template to Meta Business API for approval")
    public ResponseEntity<WhatsAppTemplateResponse> submitTemplateToMeta(
            @Parameter(description = "Template ID") @PathVariable Long id) {

        WhatsAppTemplate template = templateService.submitTemplateToMeta(id);
        return ResponseEntity.ok(WhatsAppTemplateMapper.toResponse(template));
    }

    @GetMapping("/{id}/preview")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "Preview template with sample data",
            description =
                    "Returns a preview of the template with variables replaced by sample data")
    public ResponseEntity<TemplatePreviewResponse> previewTemplate(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Sample variable values (format: 1=value1&2=value2)")
                    @RequestParam(required = false)
                    java.util.Map<String, String> variables) {

        WhatsAppTemplate template = templateService.getTemplateById(id);

        if (variables == null) {
            variables = new java.util.HashMap<>();
        }

        java.util.List<java.util.Map<String, Object>> renderedComponents =
                templateService.previewTemplate(id, variables);

        TemplatePreviewResponse response = new TemplatePreviewResponse();
        response.setTemplateId(template.getId());
        response.setName(template.getName());
        response.setLanguage(template.getLanguage());
        response.setRenderedComponents(renderedComponents);
        response.setOriginalComponents(template.getComponents());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/translations")
    @PreAuthorize("hasRole('ADMIN')")
    @Auditable(action = "SUBMIT_TRANSLATION", entityType = "WHATSAPP_TEMPLATE")
    @Operation(
            summary = "Submit template translation",
            description =
                    "Submits a locale variant of the template to Meta API with language_code parameter")
    public ResponseEntity<TemplateTranslationResponse> submitTemplateTranslation(
            @Parameter(description = "Template ID") @PathVariable Long id,
            @Parameter(description = "Translation data") @Valid @RequestBody
                    TemplateTranslationRequest request) {

        WhatsAppTemplate translatedTemplate =
                templateService.submitTemplateTranslation(
                        id,
                        request.getLanguageCode(),
                        request.getComponents(),
                        request.getDescription(),
                        request.getSetRtlDirection());

        TemplateTranslationResponse response = new TemplateTranslationResponse();
        response.setTemplateId(translatedTemplate.getId());
        response.setName(translatedTemplate.getName());
        response.setLanguageCode(translatedTemplate.getLanguage());
        response.setStatus(translatedTemplate.getStatus().name());
        response.setMetaSubmissionId(translatedTemplate.getMetaSubmissionId());
        response.setWhatsAppTemplateId(translatedTemplate.getWhatsAppTemplateId());

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
