package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingJournalMappingRepository
        extends JpaRepository<AccountingJournalMapping, Long> {

    List<AccountingJournalMapping> findByConnectionId(Long connectionId);

    void deleteByConnectionId(Long connectionId);
}
