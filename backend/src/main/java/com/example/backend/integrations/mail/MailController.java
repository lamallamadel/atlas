package com.example.backend.integrations.mail;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** E-mails Gmail et Outlook rattachés aux dossiers (SF-17 lot 1). */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "E-mails", description = "E-mails des boîtes reliées, rattachés aux dossiers")
public class MailController {

    private final MailService service;

    public MailController(MailService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/dossiers/{id}/emails")
    @Operation(summary = "E-mails rattachés au dossier (EX-MEL-010, 011)")
    public List<MailService.EmailView> ofDossier(@PathVariable Long id) {
        return service.ofDossier(id);
    }

    @PostMapping("/api/v1/dossiers/{id}/emails/attach")
    @Operation(summary = "Rattacher une conversation de sa boîte au dossier (EX-MEL-006)")
    public MailService.AttachResult attach(
            @PathVariable Long id, @RequestBody MailService.AttachRequest request) {
        return service.attach(id, request);
    }

    @DeleteMapping("/api/v1/emails/{id}/dossiers/{dossierId}")
    @Operation(summary = "Retirer un e-mail d'un dossier ; il n'y revient pas (EX-MEL-006)")
    public ResponseEntity<Void> remove(@PathVariable Long id, @PathVariable Long dossierId) {
        service.remove(id, dossierId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/integrations/mail/search")
    @Operation(summary = "Chercher dans ses propres boîtes ; rien n'est enregistré")
    public List<MailService.SearchHit> search(
            @RequestParam("q") String q,
            @RequestParam(value = "dossierId", required = false) Long dossierId) {
        return service.search(q, dossierId);
    }

    @GetMapping("/api/v1/integrations/mail/mailboxes")
    @Operation(summary = "Boîtes reliées du membre et avancement de la lecture")
    public List<MailService.MailboxView> mailboxes() {
        return service.mailboxViews();
    }

    @GetMapping("/api/v1/integrations/mail/private-senders")
    @Operation(summary = "Adresses et domaines privés du membre (EX-MEL-007)")
    public Map<String, List<String>> privateSenders() {
        return Map.of("values", service.privateSenders());
    }

    @PutMapping("/api/v1/integrations/mail/private-senders")
    @Operation(summary = "Remplacer ses adresses et domaines privés")
    public Map<String, List<String>> replacePrivateSenders(
            @RequestBody Map<String, List<String>> body) {
        return Map.of("values", service.replacePrivateSenders(body.get("values")));
    }
}
