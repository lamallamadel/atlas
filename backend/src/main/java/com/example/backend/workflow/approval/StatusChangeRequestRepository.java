package com.example.backend.workflow.approval;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StatusChangeRequestRepository extends JpaRepository<StatusChangeRequest, Long> {

    List<StatusChangeRequest> findByDossierIdOrderByIdDesc(Long dossierId);

    List<StatusChangeRequest> findByDossierIdAndStatus(Long dossierId, String status);

    List<StatusChangeRequest> findByStatusOrderByIdDesc(String status);

    List<StatusChangeRequest> findByRequestedByOrderByIdDesc(String requestedBy);

    List<StatusChangeRequest> findTop100ByOrderByIdDesc();
}
