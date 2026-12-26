package com.example.backend.repository;

import com.example.backend.entity.LeadScoringConfig;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LeadScoringConfigRepository extends JpaRepository<LeadScoringConfig, Long> {

    List<LeadScoringConfig> findByOrgIdAndIsActiveTrue(String orgId);

    Optional<LeadScoringConfig> findFirstByOrgIdAndIsActiveTrueOrderByIdDesc(String orgId);

    default Optional<LeadScoringConfig> findActiveConfig(String orgId) {
        return findFirstByOrgIdAndIsActiveTrueOrderByIdDesc(orgId);
    }

    Optional<LeadScoringConfig> findByConfigNameAndOrgId(String configName, String orgId);
}
