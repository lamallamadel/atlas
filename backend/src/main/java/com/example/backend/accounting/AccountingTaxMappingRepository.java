package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingTaxMappingRepository extends JpaRepository<AccountingTaxMapping, Long> {

    List<AccountingTaxMapping> findByConnectionId(Long connectionId);

    void deleteByConnectionId(Long connectionId);
}
