package com.example.backend.learning;

import com.example.backend.entitlement.Feature;
import com.example.backend.entitlement.RequiresFeature;
import com.example.backend.learning.ConversionScoreService.Report;
import com.example.backend.learning.ConversionScoreService.ScoreView;
import com.example.backend.learning.NextActionService.Mode;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Chances de conclure : la note d'un dossier et le pilotage du score par l'agence. */
@RestController
@RequiresFeature(Feature.MODULE_CONVERSION_SCORE)
public class ConversionScoreController {

    private final ConversionScoreService scores;

    public ConversionScoreController(ConversionScoreService scores) {
        this.scores = scores;
    }

    @GetMapping("/api/v1/dossiers/{id}/conversion-score")
    @PreAuthorize("hasAnyRole('ADMIN','PRO','MANAGER','SUPER_ADMIN')")
    public ScoreView forDossier(@PathVariable Long id) {
        return scores.forDossier(id);
    }

    @GetMapping("/api/v1/learning/conversion-score/report")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public Report report(@RequestParam(defaultValue = "12") int months) {
        return scores.report(months);
    }

    @PutMapping("/api/v1/learning/conversion-score/mode")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER','SUPER_ADMIN')")
    public Report setMode(
            @RequestBody Map<String, String> body, @RequestParam(defaultValue = "12") int months) {
        try {
            return scores.setMode(Mode.valueOf(String.valueOf(body.get("mode"))), months);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "INVALID_MODE: OFF, SHADOW ou ON.");
        }
    }
}
