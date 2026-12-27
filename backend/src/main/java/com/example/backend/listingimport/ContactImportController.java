package com.example.backend.listingimport;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Import de contacts seuls depuis un fichier Excel (.xlsx) ou CSV. */
@RestController
@RequestMapping("/api/v1/contacts/import")
@PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
@Tag(name = "Import de contacts", description = "Contacts sans dossier, depuis Excel ou CSV")
public class ContactImportController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ContactImportService service;

    public ContactImportController(ContactImportService service) {
        this.service = service;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Lire le fichier et proposer les colonnes (rien n'est écrit)")
    public ListingImportPreview preview(@RequestParam("file") MultipartFile file) {
        return service.preview(file.getOriginalFilename(), ListingImportController.bytes(file));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Créer les contacts ; une personne déjà connue est ignorée")
    public ContactImportResult importContacts(
            @RequestParam("file") MultipartFile file, @RequestParam("mapping") String mapping) {
        Map<String, Integer> map;
        try {
            map = JSON.readValue(mapping, new TypeReference<Map<String, Integer>>() {});
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Correspondance des colonnes illisible.");
        }
        return service.importContacts(
                file.getOriginalFilename(), ListingImportController.bytes(file), map);
    }
}
