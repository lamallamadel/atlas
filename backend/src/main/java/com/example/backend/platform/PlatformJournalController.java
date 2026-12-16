package com.example.backend.platform;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/journal")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Journal (plateforme)", description = "Actions de l'équipe Atlas")
public class PlatformJournalController {

    static final int MAX_SIZE = 200;

    private final PlatformJournal journal;

    public PlatformJournalController(PlatformJournal journal) {
        this.journal = journal;
    }

    @GetMapping
    @Operation(summary = "Actions de la plateforme, les plus récentes d'abord")
    public Page<PlatformJournalEntry> list(
            @RequestParam(required = false) String orgId,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return journal.search(
                orgId, action, PageRequest.of(Math.max(0, page), Math.clamp(size, 1, MAX_SIZE)));
    }
}
