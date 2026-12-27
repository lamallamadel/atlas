package com.example.backend.controller;

import com.example.backend.dto.SearchResponseDto;
import com.example.backend.service.DatabaseSearchService;
import com.example.backend.service.SearchService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/search")
@Tag(name = "Search", description = "Search API for Annonces and Dossiers")
public class SearchController {

    @Autowired(required = false)
    @Nullable
    private SearchService searchService;

    @Autowired private DatabaseSearchService databaseSearch;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @GetMapping
    @Operation(
            summary = "Search across Annonces and Dossiers",
            description =
                    "Performs full-text search with fuzzy matching and relevance scoring. Falls"
                            + " back to PostgreSQL when Elasticsearch is unavailable.")
    public ResponseEntity<SearchResponseDto> search(
            @Parameter(description = "Search query string") @RequestParam(required = false)
                    String q,
            @Parameter(description = "Filter by type: 'annonce' or 'dossier'. Omit for all types.")
                    @RequestParam(required = false)
                    String type,
            @Parameter(
                            description =
                                    "JSON-encoded filters object. Example:"
                                            + " {\"status\":\"ACTIVE\",\"city\":\"Paris\"}")
                    @RequestParam(required = false)
                    String filters,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0")
                    int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> filterMap = new HashMap<>();

        if (filters != null && !filters.isBlank()) {
            try {
                filterMap =
                        objectMapper.readValue(
                                filters, new TypeReference<Map<String, Object>>() {});
            } catch (Exception e) {
                return ResponseEntity.badRequest().build();
            }
        }

        return ResponseEntity.ok(find(q, type, filterMap, page, size));
    }

    @GetMapping("/autocomplete")
    @Operation(
            summary = "Autocomplete search",
            description = "Returns top 5 search results for autocomplete functionality")
    public ResponseEntity<SearchResponseDto> autocomplete(
            @Parameter(description = "Search query string") @RequestParam String q,
            @Parameter(description = "Filter by type: 'annonce' or 'dossier'")
                    @RequestParam(required = false)
                    String type) {
        return ResponseEntity.ok(find(q, type, Map.of(), 0, 5));
    }

    /** Le moteur de recherche s'il répond, la base sinon : jamais d'écran sans recherche. */
    private SearchResponseDto find(
            String q, String type, Map<String, Object> filters, int page, int size) {
        return Optional.ofNullable(searchService)
                .flatMap(s -> s.search(q, type, filters, page, size))
                .orElseGet(() -> databaseSearch.search(q, type, filters, page, size));
    }
}
