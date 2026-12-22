package com.example.backend.accounting;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountingConnectionRepository extends JpaRepository<AccountingConnection, Long> {

    Optional<AccountingConnection> findByOrgId(String orgId);
}
