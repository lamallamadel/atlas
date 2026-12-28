package com.example.backend.listingimport;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportJobRecordRepository extends JpaRepository<ImportJobRecordEntity, Long> {

    List<ImportJobRecordEntity> findByJobIdOrderByIdAsc(Long jobId);
}
