package com.example.backend.accounting;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingExternalRefRepository
        extends JpaRepository<AccountingExternalRef, Long> {

    Optional<AccountingExternalRef> findByConnectionIdAndObjectTypeAndObjectId(
            Long connectionId, OutboxOperation objectType, Long objectId);

    /** Dernier document connu d'un logiciel : il prouve qu'une nouvelle adresse est la sienne. */
    Optional<AccountingExternalRef> findFirstByConnectionIdAndObjectTypeOrderByIdDesc(
            Long connectionId, OutboxOperation objectType);
}
