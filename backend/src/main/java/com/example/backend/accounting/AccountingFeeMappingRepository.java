package com.example.backend.accounting;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingFeeMappingRepository extends JpaRepository<AccountingFeeMapping, Long> {

    List<AccountingFeeMapping> findByConnectionId(Long connectionId);

    void deleteByConnectionId(Long connectionId);
}
