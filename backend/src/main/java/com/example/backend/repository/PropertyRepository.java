package com.example.backend.repository;

import com.example.backend.entity.PropertyEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PropertyRepository extends JpaRepository<PropertyEntity, Long> {

    List<PropertyEntity> findByOrgIdOrderByCreatedAtDesc(String ownerOrgId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PropertyEntity p WHERE p.id = :id")
    PropertyEntity lock(@Param("id") Long id);

    /** Biens dont le titre foncier attend un contrôle de la plateforme (lot C). */
    java.util.List<com.example.backend.entity.PropertyEntity>
            findByVerificationStatusOrderByUpdatedAtAsc(String verificationStatus);
}
