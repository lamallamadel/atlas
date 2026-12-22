package com.example.backend.accounting;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingExternalRefRepository
        extends JpaRepository<AccountingExternalRef, Long> {

    Optional<AccountingExternalRef> findByConnectionIdAndObjectTypeAndObjectId(
            Long connectionId, OutboxOperation objectType, Long objectId);
}
