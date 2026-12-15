package com.example.backend.referral;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralPayoutRepository extends JpaRepository<ReferralPayoutEntity, Long> {

    Optional<ReferralPayoutEntity> findByPartnerIdAndQuarter(Long partnerId, String quarter);

    List<ReferralPayoutEntity> findByQuarterOrderByIdAsc(String quarter);

    List<ReferralPayoutEntity> findByPartnerIdOrderByIdDesc(Long partnerId);
}
