package com.example.backend.platform;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Écriture et lecture seulement : ce n'est pas un {@code JpaRepository}, pour qu'aucune suppression
 * ne soit possible (R-PLT-01).
 */
interface PlatformJournalRepository extends Repository<PlatformJournalEntry, Long> {

    PlatformJournalEntry save(PlatformJournalEntry entry);

    @Query(
            "select e from PlatformJournalEntry e where (:orgId is null or e.orgId = :orgId)"
                    + " and (:action is null or e.action = :action)"
                    + " order by e.occurredAt desc, e.id desc")
    Page<PlatformJournalEntry> search(
            @Param("orgId") String orgId, @Param("action") String action, Pageable page);
}
