package com.example.backend.accounting;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingOutboxRepository extends JpaRepository<AccountingOutbox, Long> {

    Optional<AccountingOutbox> findByConnectionIdAndIdempotencyKey(Long connectionId, String key);

    List<AccountingOutbox> findByOrgIdAndStatusInOrderByIdAsc(
            String orgId, java.util.Collection<OutboxStatus> statuses);

    List<AccountingOutbox> findBySubjectIdAndOperation(Long subjectId, OutboxOperation operation);

    List<AccountingOutbox> findByConnectionIdAndStatusInOrderByIdAsc(
            Long connectionId, java.util.Collection<OutboxStatus> statuses);

    /** Connexions qui ont une opération à tenter. */
    @Query(
            "select distinct o.connectionId from AccountingOutbox o where o.status = 'PENDING'"
                    + " and o.nextAttemptAt <= :now")
    List<Long> connectionsDue(@Param("now") LocalDateTime now);

    /** Opérations à tenter d'une connexion, dans l'ordre où elles ont été mises en file. */
    @Query(
            "select o from AccountingOutbox o where o.connectionId = :connectionId and o.status ="
                    + " 'PENDING' and o.nextAttemptAt <= :now order by o.id")
    List<AccountingOutbox> due(
            @Param("connectionId") Long connectionId, @Param("now") LocalDateTime now);
}
