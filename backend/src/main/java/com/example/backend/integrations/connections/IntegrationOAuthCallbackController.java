package com.example.backend.integrations.connections;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Retour de l'éditeur après le consentement (navigateur, sans session Atlas) : l'état signé désigne
 * le membre ; renvoie vers Paramètres → Intégrations avec le résultat (EX-INT-004).
 */
@RestController
@Tag(name = "Integrations")
public class IntegrationOAuthCallbackController {

    private final IntegrationConnectionService service;

    public IntegrationOAuthCallbackController(IntegrationConnectionService service) {
        this.service = service;
    }

    @GetMapping(IntegrationConnectionService.CALLBACK_PATH)
    @Operation(summary = "OAuth return from the editor: redirects to the integrations screen")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String error,
            @CookieValue(name = OAuthBrowserCookie.NAME, required = false) String browser,
            HttpServletResponse response) {
        String back = service.callback(code, state, error, browser);
        OAuthBrowserCookie.clear(response, service.secureCookie());
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(back)).build();
    }
}
