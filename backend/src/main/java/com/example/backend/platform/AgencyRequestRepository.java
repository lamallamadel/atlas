package com.example.backend.platform;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AgencyRequestRepository extends JpaRepository<AgencyRequestEntity, Long> {

    boolean existsByEmailAndStatus(String email, AgencyRequestEntity.Status status);

    @Query(
            "select r from AgencyRequestEntity r where (:status is null or r.status = :status)"
                    + " order by r.createdAt, r.id")
    Page<AgencyRequestEntity> search(
            @Param("status") AgencyRequestEntity.Status status, Pageable page);

    /** Verrouille la ligne : deux décisions simultanées passent l'une après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AgencyRequestEntity r where r.id = :id")
    Optional<AgencyRequestEntity> findForDecision(@Param("id") Long id);
}
