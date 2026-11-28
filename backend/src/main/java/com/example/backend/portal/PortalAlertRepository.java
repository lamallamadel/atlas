package com.example.backend.portal;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortalAlertRepository extends JpaRepository<PortalAlertEntity, Long> {

    Optional<PortalAlertEntity> findByToken(String token);

    List<PortalAlertEntity> findByStatus(String status);

    List<PortalAlertEntity> findByPhoneAndStatus(String phone, String status);
}
