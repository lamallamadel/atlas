package com.example.backend.followup;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowUpPlanRepository extends JpaRepository<FollowUpPlan, Long> {

    Optional<FollowUpPlan> findFirstByOrgIdAndDossierIdOrderByIdDesc(String orgId, Long dossierId);

    List<FollowUpPlan> findByOrgIdAndDossierIdAndStatusIn(
            String orgId, Long dossierId, Collection<String> statuses);

    List<FollowUpPlan> findByOrgIdAndStatusOrderBySilentSinceAscIdAsc(
            String orgId, String status, Pageable page);

    long countByOrgIdAndValidatedAtGreaterThanEqual(String orgId, LocalDateTime since);

    long countByOrgIdAndStopReasonAndStoppedAtGreaterThanEqual(
            String orgId, String reason, LocalDateTime since);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<FollowUpPlan> findByOrgIdAndId(String orgId, Long id);

    long countByOrgIdAndStatus(String orgId, String status);

    long countByOrgIdAndCreatedAtGreaterThanEqual(String orgId, LocalDateTime since);
}
