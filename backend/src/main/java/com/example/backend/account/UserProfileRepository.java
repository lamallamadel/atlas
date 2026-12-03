package com.example.backend.account;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserProfileRepository extends JpaRepository<UserProfileEntity, Long> {

    Optional<UserProfileEntity> findByOrgIdAndUserId(String orgId, String userId);

    List<UserProfileEntity> findByOrgId(String orgId);
}
