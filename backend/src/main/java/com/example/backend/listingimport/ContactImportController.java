package com.example.backend.listingimport;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Import de contacts seuls depuis un fichier Excel (.xlsx) ou CSV. */
@RestController
@RequestMapping("/api/v1/contacts/import")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@Tag(name = "Import de contacts", description = "Contacts sans dossier, depuis Excel ou CSV")
public class ContactImportController {

    private final ContactImportService service;

    public ContactImportController(ContactImportService service) {
        this.service = service;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Lire le fichier et proposer les colonnes (rien n'est écrit)")
    public ListingImportPreview preview(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet) {
        return service.preview(
                file.getOriginalFilename(), ListingImportController.bytes(file), sheet);
    }

    @PostMapping(value = "/simulate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Simuler l'import de contacts : rien n'est écrit (SF-31)")
    public ImportReport simulate(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "rowModes", required = false) String rowModes,
            @RequestParam(value = "corrections", required = false) String corrections,
            @RequestParam(value = "consentOrigin", required = false) String consentOrigin,
            @RequestParam(value = "consentChannels", required = false) String consentChannels,
            @RequestParam(value = "consentType", required = false) String consentType) {
        return service.simulate(
                file.getOriginalFilename(),
                ListingImportController.bytes(file),
                sheet,
                ListingImportController.fieldMap(mapping),
                GuidedImport.choices(
                        duplicates,
                        rowModes,
                        corrections,
                        consentOrigin,
                        consentChannels,
                        consentType,
                        null));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Créer les contacts ; une personne déjà connue est complétée ou ignorée")
    public ImportReport importContacts(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "expected", required = false) String expected,
            @RequestParam(value = "rowModes", required = false) String rowModes,
            @RequestParam(value = "corrections", required = false) String corrections,
            @RequestParam(value = "consentOrigin", required = false) String consentOrigin,
            @RequestParam(value = "consentChannels", required = false) String consentChannels,
            @RequestParam(value = "consentType", required = false) String consentType) {
        return service.importContacts(
                file.getOriginalFilename(),
                ListingImportController.bytes(file),
                sheet,
                ListingImportController.fieldMap(mapping),
                GuidedImport.choices(
                        duplicates,
                        rowModes,
                        corrections,
                        consentOrigin,
                        consentChannels,
                        consentType,
                        expected));
    }
}
