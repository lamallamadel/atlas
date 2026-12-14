package com.example.backend.adoption;

import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/onboarding")
@Tag(name = "Tenant Onboarding", description = "Onboarding wizard and progress tracking")
public class TrialChecklistController {

    private final TrialChecklistService checklist;

    public TrialChecklistController(TrialChecklistService checklist) {
        this.checklist = checklist;
    }

    @GetMapping("/checklist")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO', 'MANAGER', 'SUPER_ADMIN')")
    @Operation(
            summary = "Trial getting-started checklist",
            description =
                    "Étapes de démarrage lues dans les données de l'agence : leads, WhatsApp,"
                            + " équipe, annonces ; et fin de l'essai quand l'agence est en essai")
    public TrialChecklistService.Checklist checklist() {
        return checklist.checklist(TenantContext.getOrgId());
    }
}
