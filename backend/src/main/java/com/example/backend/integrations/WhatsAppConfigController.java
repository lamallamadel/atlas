package com.example.backend.integrations;

import com.example.backend.integrations.WhatsAppConfigService.ConfigUpdate;
import com.example.backend.integrations.WhatsAppConfigService.ConfigView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Configuration WhatsApp Business de l'agence (administrateur seulement, vérifié par {@link
 * WhatsAppConfigService}). Les secrets s'écrivent, ils ne se relisent pas.
 */
@RestController
@RequestMapping("/api/v1/integrations/whatsapp/config")
@Tag(name = "WhatsApp configuration", description = "Connexion de l'agence à WhatsApp Business")
@PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
public class WhatsAppConfigController {

    private final WhatsAppConfigService service;

    public WhatsAppConfigController(WhatsAppConfigService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Configuration (sans secrets) et adresses à coller dans Meta")
    public ConfigView view() {
        return service.view();
    }

    @PutMapping
    @Operation(summary = "Enregistrer après contrôle du numéro auprès de Meta")
    public ConfigView save(@RequestBody ConfigUpdate update) {
        return service.save(update);
    }

    @PostMapping("/test")
    @Operation(summary = "Contrôler de nouveau la connexion avec le jeton enregistré")
    public ConfigView test() {
        return service.test();
    }

    @PutMapping("/enabled")
    @Operation(summary = "Activer ou suspendre l'envoi par WhatsApp")
    public ConfigView enabled(@RequestBody Map<String, Boolean> body) {
        return service.setEnabled(Boolean.TRUE.equals(body.get("enabled")));
    }

    @DeleteMapping
    @Operation(summary = "Supprimer la configuration et ses secrets")
    public ConfigView delete() {
        return service.delete();
    }
}
