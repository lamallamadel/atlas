package com.example.backend.repository;

import com.example.backend.entity.MandateSignatureEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MandateSignatureRepository extends JpaRepository<MandateSignatureEntity, Long> {

    List<MandateSignatureEntity> findByDocumentIdOrderBySignedAtAsc(Long documentId);

    Optional<MandateSignatureEntity> findByDocumentIdAndSignerRole(
            Long documentId, String signerRole);
}
