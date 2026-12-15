package com.example.backend.referral;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralPartnerRepository extends JpaRepository<ReferralPartnerEntity, Long> {

    Optional<ReferralPartnerEntity> findByOrgId(String orgId);

    List<ReferralPartnerEntity> findByTypeOrderByCreatedAtDesc(Referral.PartnerType type);

    List<ReferralPartnerEntity> findAllByOrderByCreatedAtDesc();
}
