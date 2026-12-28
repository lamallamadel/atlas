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

/** Import de sociétés (SF-03, EX-CRM-040) ; réservé au responsable de l'agence (EX-CRM-046). */
@RestController
@RequestMapping("/api/v1/companies/import")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
@Tag(name = "Import de sociétés", description = "Sociétés depuis Excel ou CSV")
public class CompanyImportController {

    private final CompanyImportService service;

    public CompanyImportController(CompanyImportService service) {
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
    @Operation(summary = "Simuler l'import de sociétés : rien n'est écrit")
    public ImportReport simulate(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "rowModes", required = false) String rowModes,
            @RequestParam(value = "corrections", required = false) String corrections) {
        return service.simulate(
                file.getOriginalFilename(),
                ListingImportController.bytes(file),
                sheet,
                ListingImportController.fieldMap(mapping),
                GuidedImport.choices(duplicates, rowModes, corrections, null, null, null, null));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Créer les sociétés ; une société déjà connue est complétée ou ignorée")
    public ImportReport importCompanies(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "expected", required = false) String expected,
            @RequestParam(value = "rowModes", required = false) String rowModes,
            @RequestParam(value = "corrections", required = false) String corrections) {
        return service.importCompanies(
                file.getOriginalFilename(),
                ListingImportController.bytes(file),
                sheet,
                ListingImportController.fieldMap(mapping),
                GuidedImport.choices(
                        duplicates, rowModes, corrections, null, null, null, expected));
    }
}
