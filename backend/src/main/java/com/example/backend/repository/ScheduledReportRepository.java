package com.example.backend.repository;

import com.example.backend.entity.ScheduledReportEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface ScheduledReportRepository extends JpaRepository<ScheduledReportEntity, Long> {

    Page<ScheduledReportEntity> findByOrgId(String orgId, Pageable pageable);

    List<ScheduledReportEntity> findByOrgIdAndEnabled(String orgId, Boolean enabled);

    @Query(
            "SELECT sr FROM ScheduledReportEntity sr WHERE sr.enabled = true AND sr.nextRunAt <= :now")
    List<ScheduledReportEntity> findDueReports(LocalDateTime now);

    /** Prend l'échéance {@code due} : 1 pour le premier appel, 0 pour les suivants. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "UPDATE ScheduledReportEntity sr SET sr.nextRunAt = :next"
                    + " WHERE sr.id = :id AND sr.nextRunAt = :due AND sr.enabled = true")
    int claim(Long id, LocalDateTime due, LocalDateTime next);
}
