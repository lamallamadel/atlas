package com.example.backend.ai;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Appels aux modèles par agence et par fonction, pour l'équipe Atlas. */
@RestController
@RequestMapping("/api/v1/admin/ai")
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class AiUsageController {

    private final AiCallLog calls;

    public AiUsageController(AiCallLog calls) {
        this.calls = calls;
    }

    @GetMapping("/usage")
    public List<AiCallLog.Usage> usage(@RequestParam(defaultValue = "30") int days) {
        return calls.usage(Math.max(1, Math.min(365, days)));
    }
}
