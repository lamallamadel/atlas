package com.example.backend.followup;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowUpStepRepository extends JpaRepository<FollowUpStep, Long> {

    List<FollowUpStep> findByPlanIdInOrderByPlanIdAscPositionAsc(Collection<Long> planIds);
}
