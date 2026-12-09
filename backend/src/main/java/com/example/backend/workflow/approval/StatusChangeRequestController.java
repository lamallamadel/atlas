package com.example.backend.workflow.approval;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Demandes de passage de statut en attente de validation (managers et administrateur). */
@RestController
@RequestMapping("/api/v1/status-change-requests")
@Tag(name = "Status change approvals")
public class StatusChangeRequestController {

    private final StatusChangeApprovalService service;

    public StatusChangeRequestController(StatusChangeApprovalService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary =
                    "Requests of a dossier, or of the agency (managers), or the caller's own"
                            + " (agents)")
    public List<StatusChangeApprovalService.RequestView> list(
            @RequestParam(required = false) Long dossierId,
            @RequestParam(required = false) String status) {
        return service.list(dossierId, status);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Approve: the move is applied in the approver's name")
    public StatusChangeApprovalService.RequestView approve(
            @PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return service.approve(id, body == null ? null : body.get("note"));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Reject the request; the dossier keeps its status")
    public StatusChangeApprovalService.RequestView reject(
            @PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        return service.reject(id, body == null ? null : body.get("note"));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Withdraw one's own pending request")
    public StatusChangeApprovalService.RequestView cancel(@PathVariable Long id) {
        return service.cancel(id);
    }
}
