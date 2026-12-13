package com.example.backend.repository;

import com.example.backend.entity.MandateDocumentEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MandateDocumentRepository extends JpaRepository<MandateDocumentEntity, Long> {

    Optional<MandateDocumentEntity> findByMandateId(Long mandateId);
}
