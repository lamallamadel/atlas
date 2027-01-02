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

    long countByOrgIdAndStatus(String orgId, String status);

    long countByOrgIdAndCreatedAtGreaterThanEqual(String orgId, LocalDateTime since);
}
