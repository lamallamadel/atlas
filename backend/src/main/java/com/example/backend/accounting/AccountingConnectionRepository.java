package com.example.backend.accounting;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountingConnectionRepository extends JpaRepository<AccountingConnection, Long> {

    /** Le logiciel actif de l'agence, relié ou délié ; jamais un logiciel remplacé. */
    @Query("select a from AccountingConnection a where a.orgId = :orgId and a.replacedAt is null")
    Optional<AccountingConnection> findByOrgId(@Param("orgId") String orgId);

    /** Les logiciels remplacés de l'agence. */
    List<AccountingConnection> findByOrgIdAndReplacedAtIsNotNull(String orgId);

    /** Verrou de ligne : une seule opération à la fois par connexion (R-CPT-05). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccountingConnection a where a.id = :id")
    Optional<AccountingConnection> lock(@Param("id") Long id);
}
