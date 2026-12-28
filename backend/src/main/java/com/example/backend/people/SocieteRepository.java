package com.example.backend.people;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocieteRepository extends JpaRepository<SocieteEntity, Long> {

    Optional<SocieteEntity> findFirstByOrgIdAndIce(String orgId, String ice);

    /** Même nom, sans tenir compte des majuscules (import guidé, SF-03 EX-CRM-039). */
    @Query(
            "SELECT s FROM SocieteEntity s WHERE s.orgId = :orgId AND LOWER(TRIM(s.name)) ="
                    + " LOWER(TRIM(:name)) ORDER BY s.id")
    java.util.List<SocieteEntity> findByName(
            @Param("orgId") String orgId, @Param("name") String name);

    @Query(
            "SELECT s FROM SocieteEntity s WHERE s.orgId = :orgId AND (LOWER(s.name) LIKE :q ESCAPE"
                    + " '\\' OR s.ice LIKE :q ESCAPE '\\') ORDER BY LOWER(s.name), s.id")
    Page<SocieteEntity> search(
            @Param("orgId") String orgId, @Param("q") String q, Pageable pageable);
}
