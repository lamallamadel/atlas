package com.example.backend.accounting;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingSyncLogRepository extends JpaRepository<AccountingSyncLog, Long> {

    List<AccountingSyncLog> findByOutboxIdOrderByIdAsc(Long outboxId);

    /** Efface le contenu des échanges de plus de 24 mois ; la ligne reste (EX-CPT-019). */
    @Modifying
    @Query(
            "update AccountingSyncLog l set l.message = null, l.purgedAt = :now"
                    + " where l.createdAt < :before and l.purgedAt is null")
    int purgeBefore(@Param("before") LocalDateTime before, @Param("now") LocalDateTime now);
}
