package com.example.backend.dossiermandate;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DossierMandateEstimateRepository
        extends JpaRepository<DossierMandateEstimateEntity, Long> {

    Optional<DossierMandateEstimateEntity> findByDossierId(Long dossierId);
}
