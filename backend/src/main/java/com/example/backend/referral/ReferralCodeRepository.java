package com.example.backend.referral;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralCodeRepository extends JpaRepository<ReferralCodeEntity, Long> {

    Optional<ReferralCodeEntity> findByCode(String code);

    boolean existsByCode(String code);

    List<ReferralCodeEntity> findByPartnerIdOrderByCreatedAtDesc(Long partnerId);
}
