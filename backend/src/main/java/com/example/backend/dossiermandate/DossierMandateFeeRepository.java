package com.example.backend.dossiermandate;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DossierMandateFeeRepository extends JpaRepository<DossierMandateFeeEntity, Long> {

    Optional<DossierMandateFeeEntity> findByDossierId(Long dossierId);
}
