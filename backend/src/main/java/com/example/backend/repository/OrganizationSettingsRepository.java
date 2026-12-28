package com.example.backend.repository;

import com.example.backend.entity.OrganizationSettings;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrganizationSettingsRepository extends JpaRepository<OrganizationSettings, Long> {

    Optional<OrganizationSettings> findByOrgId(String orgId);

    /** Réglages relus dans la base, sans passer par l'entité déjà chargée. */
    @Query("SELECT s.settings FROM OrganizationSettings s WHERE s.orgId = :orgId")
    List<Map<String, Object>> findSettingsMap(@Param("orgId") String orgId);

    boolean existsByOrgId(String orgId);

    void deleteByOrgId(String orgId);
}
