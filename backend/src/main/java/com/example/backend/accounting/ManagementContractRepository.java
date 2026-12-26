package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ManagementContractRepository extends JpaRepository<ManagementContract, Long> {

    List<ManagementContract> findByAccountIdOrderByStartsOnDescIdDesc(Long accountId);

    /** Contrats dont un mois commencé peut rester à préparer, toutes agences (tâche de fond). */
    @Query(
            "SELECT c FROM ManagementContract c WHERE c.nextPeriod <= :month AND EXISTS (SELECT 1"
                    + " FROM AccountEntity a WHERE a.id = c.accountId AND a.status <> 'CLOSED')"
                    + " ORDER BY c.orgId, c.id")
    List<ManagementContract> due(@Param("month") String month);
}
