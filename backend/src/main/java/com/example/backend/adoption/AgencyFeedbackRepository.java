package com.example.backend.adoption;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgencyFeedbackRepository extends JpaRepository<AgencyFeedbackEntity, Long> {

    Optional<AgencyFeedbackEntity> findByOrgId(String orgId);

    List<AgencyFeedbackEntity> findByStatusOrderByAnsweredAtDesc(String status);
}
