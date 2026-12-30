package com.example.backend.controller;

import com.example.backend.dto.WhatsAppReplyRequest;
import com.example.backend.dto.WhatsAppReplyResponse;
import com.example.backend.dto.WhatsAppTemplateOption;
import com.example.backend.dto.WhatsAppTemplateSendRequest;
import com.example.backend.dto.WhatsAppWindow;
import com.example.backend.service.DossierWhatsAppService;
import com.example.backend.service.DossierWhatsAppTemplateService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dossiers/{dossierId}/whatsapp")
@Tag(name = "WhatsApp dossier", description = "Conversation WhatsApp d'un dossier")
public class DossierWhatsAppController {

    private final DossierWhatsAppService service;
    private final DossierWhatsAppTemplateService templateService;

    public DossierWhatsAppController(
            DossierWhatsAppService service, DossierWhatsAppTemplateService templateService) {
        this.service = service;
        this.templateService = templateService;
    }

    @GetMapping("/window")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Réponse libre possible, modèle obligatoire, ou WhatsApp non relié")
    public WhatsAppWindow window(@PathVariable Long dossierId) {
        return service.window(dossierId);
    }

    @GetMapping("/templates")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Modèles prêts pour ce client : texte complété et blocages (n'envoie rien)")
    public List<WhatsAppTemplateOption> templates(
            @PathVariable Long dossierId, @RequestParam(required = false) Long annonceId) {
        return templateService.options(dossierId, annonceId);
    }

    @PostMapping("/templates/send")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Envoyer un modèle approuvé par Meta (possible hors de la fenêtre de 24 h)")
    public WhatsAppReplyResponse sendTemplate(
            @PathVariable Long dossierId, @RequestBody WhatsAppTemplateSendRequest request) {
        return templateService.send(dossierId, request);
    }

    @PostMapping("/reply")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Répondre au client sur WhatsApp (fenêtre de 24 h, accord « suivi »)")
    public WhatsAppReplyResponse reply(
            @PathVariable Long dossierId, @RequestBody WhatsAppReplyRequest request) {
        return service.reply(dossierId, request == null ? null : request.message());
    }
}
