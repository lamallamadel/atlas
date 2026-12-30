package com.example.backend.controller;

import com.example.backend.aspect.Auditable;
import com.example.backend.whatsapptemplates.WhatsAppTemplateService;
import com.example.backend.whatsapptemplates.WhatsAppTemplateService.Overview;
import com.example.backend.whatsapptemplates.WhatsAppTemplateService.View;
import com.example.backend.whatsapptemplates.WhatsAppTemplateService.Write;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Modèles WhatsApp de l'agence : administrateur et managers. */
@RestController
@RequestMapping("/api/whatsapp/templates")
@PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
@Tag(name = "WhatsApp Templates", description = "Modèles WhatsApp de l'agence")
public class WhatsAppTemplateController {

    public record PrepareRequest(@NotBlank String name) {}

    private final WhatsAppTemplateService service;

    public WhatsAppTemplateController(WhatsAppTemplateService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Modèles, bibliothèque d'Atlas, parties variables et état de la liaison")
    public Overview overview() {
        return service.overview();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Auditable(action = "CREATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Écrire un modèle, en brouillon")
    public View create(@RequestBody Write request) {
        return service.create(request);
    }

    @PostMapping("/prepare")
    @Auditable(action = "PREPARE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Ajouter un modèle de la bibliothèque, en brouillon")
    public List<View> prepare(@Valid @RequestBody PrepareRequest request) {
        return service.prepare(request.name());
    }

    @PutMapping("/{id}")
    @Auditable(action = "UPDATE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Modifier ; un modèle approuvé garde son texte jusqu'au prochain envoi")
    public View update(@PathVariable Long id, @RequestBody Write request) {
        return service.update(id, request);
    }

    @PostMapping("/{id}/submit")
    @Auditable(action = "SUBMIT", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Envoyer à Meta pour approbation")
    public View submit(@PathVariable Long id) {
        return service.submit(id);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Relire chez Meta l'état des modèles envoyés")
    public Overview refresh() {
        return service.refresh();
    }

    @PostMapping("/{id}/withdraw")
    @Auditable(action = "WITHDRAW", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Retirer : plus personne ne peut l'envoyer")
    public View withdraw(@PathVariable Long id) {
        return service.withdraw(id);
    }

    @PostMapping("/{id}/restore")
    @Auditable(action = "RESTORE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Remettre un modèle retiré")
    public View restore(@PathVariable Long id) {
        return service.restore(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Auditable(action = "DELETE", entityType = "WHATSAPP_TEMPLATE")
    @Operation(summary = "Supprimer un brouillon jamais envoyé")
    public void delete(@PathVariable Long id) {
        service.delete(id);
    }
}
