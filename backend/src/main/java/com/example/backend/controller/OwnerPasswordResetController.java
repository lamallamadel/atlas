package com.example.backend.controller;

import com.example.backend.owner.OwnerPasswordResetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Mot de passe oublié d'un propriétaire, par code SMS (page {@code /proprietaire/mot-de-passe}).
 * Public, sous {@code /api/v1/portal/} comme l'inscription.
 */
@RestController
@RequestMapping("/api/v1/portal/owner/password-reset")
@Tag(name = "Owner password reset", description = "Mot de passe oublié d'un propriétaire, par SMS")
public class OwnerPasswordResetController {

    private final OwnerPasswordResetService resets;

    public OwnerPasswordResetController(OwnerPasswordResetService resets) {
        this.resets = resets;
    }

    @PostMapping("/start")
    @Operation(summary = "Envoie un code si un compte propriétaire existe pour ce numéro")
    public ResponseEntity<Map<String, String>> start(
            @RequestBody OwnerPasswordResetService.StartRequest request, HttpServletRequest http) {
        resets.start(request, clientIp(http));
        // Même réponse qu'un compte existe ou non.
        return ResponseEntity.accepted().body(Map.of("status", "CODE_SENT_IF_ACCOUNT"));
    }

    @PostMapping("/complete")
    @Operation(summary = "Vérifie le code et remplace le mot de passe ; ferme les sessions")
    public ResponseEntity<Map<String, String>> complete(
            @RequestBody OwnerPasswordResetService.CompleteRequest request) {
        resets.complete(request);
        return ResponseEntity.ok(Map.of("status", "PASSWORD_CHANGED"));
    }

    private static String clientIp(HttpServletRequest http) {
        String cf = http.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) {
            return cf.trim();
        }
        return http.getRemoteAddr();
    }
}
