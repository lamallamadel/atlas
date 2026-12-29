package com.example.backend.integrations.contacts;

import com.example.backend.listingimport.AppContactImportService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Import des contacts Google et Outlook d'un membre (SF-18). */
@RestController
@RequestMapping("/api/v1/integrations/contacts")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "Import des contacts", description = "Contacts Google et Outlook choisis par le membre")
public class AppContactsController {

    private final AppContactsService service;

    public AppContactsController(AppContactsService service) {
        this.service = service;
    }

    @GetMapping("/connections")
    @Operation(summary = "Carnets reliés par le membre")
    public List<AppContactsService.ConnectionView> connections() {
        return service.connections();
    }

    @GetMapping("/{connectionId}/candidates")
    @Operation(summary = "Lire le carnet chez l'éditeur ; rien n'est enregistré (EX-CTC-002)")
    public AppContactsService.BookView candidates(
            @PathVariable Long connectionId,
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "group", required = false) String group) {
        return service.book(connectionId, q, group);
    }

    @PostMapping("/{connectionId}/import")
    @Operation(summary = "Simuler ou importer les contacts choisis, suivre les groupes cochés")
    public AppContactImportService.Report importContacts(
            @PathVariable Long connectionId,
            @RequestBody AppContactsService.ImportRequest request) {
        return service.importContacts(connectionId, request);
    }

    @PostMapping("/{connectionId}/proposals/dismiss")
    @Operation(summary = "Écarter des contacts proposés dans les groupes suivis")
    public Map<String, Integer> dismiss(
            @PathVariable Long connectionId, @RequestBody Map<String, List<String>> body) {
        return Map.of("dismissed", service.dismiss(connectionId, body.get("ids")));
    }

    @GetMapping("/groups")
    @Operation(summary = "Groupes suivis du membre")
    public List<AppContactsService.FollowedGroup> groups() {
        return service.followedGroups();
    }

    @DeleteMapping("/groups/{id}")
    @Operation(summary = "Ne plus suivre un groupe")
    public ResponseEntity<Void> unfollow(@PathVariable Long id) {
        service.unfollow(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/dossiers")
    @Operation(summary = "Créer un dossier pour un contact importé (EX-CTC-005)")
    public AppContactsService.DossierCreated dossier(
            @RequestBody AppContactsService.DossierRequest request) {
        return service.createDossier(request);
    }
}
