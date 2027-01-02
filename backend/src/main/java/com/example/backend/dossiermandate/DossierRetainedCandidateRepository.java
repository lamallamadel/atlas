package com.example.backend.dossiermandate;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DossierRetainedCandidateRepository
        extends JpaRepository<DossierRetainedCandidateEntity, Long> {

    Optional<DossierRetainedCandidateEntity> findByDossierId(Long dossierId);
}
