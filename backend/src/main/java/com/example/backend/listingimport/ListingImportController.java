package com.example.backend.listingimport;

import com.example.backend.entity.enums.AnnonceType;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Import d'annonces et de propriétaires depuis un fichier Excel (.xlsx) ou CSV. */
@RestController
@RequestMapping("/api/v1/annonces/import")
@Tag(name = "Import d'annonces", description = "Import d'annonces depuis Excel ou CSV")
public class ListingImportController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ListingImportService service;

    public ListingImportController(ListingImportService service) {
        this.service = service;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary =
                    "Lire le fichier et proposer une correspondance des colonnes (rien n'est"
                            + " écrit)")
    public ResponseEntity<ListingImportPreview> preview(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet) {
        return ResponseEntity.ok(service.preview(file.getOriginalFilename(), bytes(file), sheet));
    }

    @PostMapping(value = "/simulate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Simuler l'import : ce qui serait créé, complété, ignoré, refusé (SF-31)",
            description =
                    "Mêmes contrôles que l'import, rien n'est écrit. duplicates : COMPLETE"
                            + " (défaut), IGNORE ou REPLACE (administrateur).")
    public ResponseEntity<ImportReport> simulate(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "defaultType", required = false) String defaultType,
            @RequestParam(value = "duplicates", required = false) String duplicates) {
        return ResponseEntity.ok(
                service.simulate(
                        file.getOriginalFilename(),
                        bytes(file),
                        sheet,
                        mapping(mapping),
                        defaultType(defaultType),
                        duplicates(duplicates)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PRO')")
    @Operation(
            summary = "Importer les annonces (en brouillon) et leurs propriétaires",
            description =
                    "mapping : objet JSON champ → index de colonne, par exemple"
                            + " {\"TITLE\":0,\"CITY\":2}. defaultType : SALE ou RENT si aucune"
                            + " colonne Transaction. expected : sort de chaque ligne annoncé par la"
                            + " simulation, pour dire au bilan quelles lignes ont changé. linkOwners"
                            + " : objet JSON ligne → fiche du propriétaire déjà connu que l'agent a"
                            + " coché dans la simulation, par exemple {\"3\":42} ; une ligne non"
                            + " cochée reçoit un nouveau propriétaire.")
    public ResponseEntity<ImportReport> importListings(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "sheet", required = false) String sheet,
            @RequestParam("mapping") String mapping,
            @RequestParam(value = "defaultType", required = false) String defaultType,
            @RequestParam(value = "duplicates", required = false) String duplicates,
            @RequestParam(value = "expected", required = false) String expected,
            @RequestParam(value = "linkOwners", required = false) String linkOwners) {
        return ResponseEntity.ok(
                service.importListings(
                        file.getOriginalFilename(),
                        bytes(file),
                        sheet,
                        mapping(mapping),
                        defaultType(defaultType),
                        duplicates(duplicates),
                        ImportJobs.expectedOf(expected),
                        linkOwners(linkOwners)));
    }

    /** Lignes cochées → fiche proposée : { "3": 42 }. Vide si rien n'est coché. */
    static Map<Integer, Long> linkOwners(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<Integer, Long> raw =
                    JSON.readValue(json, new TypeReference<Map<Integer, Long>>() {});
            return raw == null ? Map.of() : raw;
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Liste des propriétaires à rattacher illisible.");
        }
    }

    /** Correspondance { CHAMP: index de colonne } envoyée par l'écran, sans contrôle du champ. */
    public static Map<String, Integer> fieldMap(String json) {
        try {
            Map<String, Integer> raw =
                    JSON.readValue(json, new TypeReference<Map<String, Integer>>() {});
            return raw == null ? Map.of() : raw;
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Correspondance des colonnes illisible.");
        }
    }

    /**
     * Choix face aux doublons ; « Remplacer » est réservé à l'administrateur (SF-31, proposition de
     * Q-QDD-03).
     */
    public static DuplicateMode duplicates(String raw) {
        DuplicateMode mode = DuplicateMode.parse(raw);
        if (mode == DuplicateMode.REPLACE) {
            var auth =
                    org.springframework.security.core.context.SecurityContextHolder.getContext()
                            .getAuthentication();
            boolean admin =
                    auth != null
                            && auth.getAuthorities().stream()
                                    .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
            if (!admin) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Seul l'administrateur peut remplacer les fiches existantes.");
            }
        }
        return mode;
    }

    static Map<ListingImportField, Integer> mapping(String json) {
        Map<String, Integer> raw;
        try {
            raw = JSON.readValue(json, new TypeReference<Map<String, Integer>>() {});
        } catch (IOException | RuntimeException e) {
            throw new IllegalArgumentException("Correspondance des colonnes illisible.");
        }
        Map<ListingImportField, Integer> map = new EnumMap<>(ListingImportField.class);
        if (raw != null) {
            raw.forEach(
                    (key, column) -> {
                        ListingImportField field;
                        try {
                            field = ListingImportField.valueOf(key);
                        } catch (IllegalArgumentException e) {
                            throw new IllegalArgumentException("Champ inconnu : " + key);
                        }
                        if (column != null) {
                            map.put(field, column);
                        }
                    });
        }
        return map;
    }

    private static AnnonceType defaultType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return switch (value.trim().toUpperCase()) {
            case "SALE" -> AnnonceType.SALE;
            case "RENT" -> AnnonceType.RENT;
            default -> throw new IllegalArgumentException("defaultType : SALE ou RENT.");
        };
    }

    public static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Le fichier est vide.");
        }
        if (file.getSize() > ImportFileReader.MAX_BYTES) {
            throw new IllegalArgumentException("Le fichier dépasse 10 Mo.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("Fichier illisible.");
        }
    }
}
