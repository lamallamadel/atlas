package com.example.backend.branding;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Fiche annonce imprimable aux couleurs de l'agence (lot 4). */
@RestController
@Tag(name = "Annonces", description = "Fiche annonce imprimable")
public class ListingSheetController {

    private final ListingSheetService sheets;

    public ListingSheetController(ListingSheetService sheets) {
        this.sheets = sheets;
    }

    @GetMapping("/api/v1/annonces/{id}/fiche")
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(summary = "Fiche annonce imprimable (HTML autonome)")
    public ResponseEntity<byte[]> sheet(@PathVariable Long id) {
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .cacheControl(CacheControl.noStore())
                .body(sheets.sheet(id).getBytes(StandardCharsets.UTF_8));
    }
}
