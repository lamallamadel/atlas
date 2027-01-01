package com.example.backend.dossierfinance;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DossierFinanceRepository extends JpaRepository<DossierFinanceEntity, Long> {

    Optional<DossierFinanceEntity> findByDossierId(Long dossierId);
}
