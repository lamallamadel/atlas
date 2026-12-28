package com.example.backend.branding;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Expéditeur des e-mails de l'agence (SF-13, EX-MB-006), carte « Expéditeur des e-mails » de
 * Paramètres → Informations. Administrateur de l'agence seulement.
 */
@RestController
@RequestMapping("/api/v1/agency/email-sender")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Agency Branding", description = "Expéditeur des e-mails de l'agence")
public class AgencySenderController {

    private final AgencySenderService senders;

    public AgencySenderController(AgencySenderService senders) {
        this.senders = senders;
    }

    @GetMapping
    @Operation(summary = "Expéditeur des e-mails de l'agence (sans le mot de passe)")
    public AgencySenderService.SenderView get() {
        return senders.get(TenantContext.getOrgId());
    }

    @PutMapping
    @Operation(summary = "Relier le serveur d'e-mail de l'agence")
    public AgencySenderService.SenderView save(
            @RequestBody(required = false) AgencySenderService.SenderRequest request) {
        return senders.save(TenantContext.getOrgId(), request);
    }

    @DeleteMapping
    @Operation(summary = "Ne plus envoyer d'e-mails depuis l'adresse de l'agence")
    public ResponseEntity<Void> remove() {
        senders.remove(TenantContext.getOrgId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/test")
    @Operation(summary = "Envoyer un e-mail d'essai à l'administrateur")
    public AgencySenderService.TestResult test() {
        return senders.test(TenantContext.getOrgId(), CurrentUser.email());
    }
}
