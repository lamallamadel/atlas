package com.example.backend.platform;

import com.example.backend.util.CurrentUser;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Journal des actions de l'équipe Atlas (SF-26). Distinct d'{@code audit_event}, qui appartient à
 * l'agence et lui est visible.
 */
@Service
public class PlatformJournal {

    private static final String UNKNOWN = "?";

    private final PlatformJournalRepository entries;

    PlatformJournal(PlatformJournalRepository entries) {
        this.entries = entries;
    }

    /** Écrit la ligne dans la transaction de l'action : les deux sont validées ou annulées. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String orgId, String target, String reason) {
        entries.save(
                new PlatformJournalEntry(
                        LocalDateTime.now(),
                        cut(CurrentUser.id().orElse(UNKNOWN), 255),
                        cut(CurrentUser.displayName().orElse(UNKNOWN), 255),
                        action,
                        cut(orgId, 255),
                        cut(target, 255),
                        cut(reason, 500)));
    }

    /** Plus récent d'abord ; un filtre vide ne filtre pas. */
    @Transactional(readOnly = true)
    public Page<PlatformJournalEntry> search(String orgId, String action, Pageable page) {
        return entries.search(cut(orgId, 255), cut(action, 64), page);
    }

    /** Vide devient {@code null} ; trop long est coupé à la taille de la colonne. */
    private static String cut(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
