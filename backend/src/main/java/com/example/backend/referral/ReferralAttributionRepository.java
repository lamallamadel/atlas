package com.example.backend.referral;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralAttributionRepository
        extends JpaRepository<ReferralAttributionEntity, Long> {

    List<ReferralAttributionEntity> findByPartnerIdOrderByCreatedAtDesc(Long partnerId);

    List<ReferralAttributionEntity> findByDossierId(Long dossierId);

    List<ReferralAttributionEntity> findByReferredOrgId(String referredOrgId);

    List<ReferralAttributionEntity> findByLeadEmailIgnoreCase(String leadEmail);

    List<ReferralAttributionEntity> findByStatusOrderByCreatedAtDesc(
            Referral.AttributionStatus status);

    List<ReferralAttributionEntity> findByStatusIn(Collection<Referral.AttributionStatus> statuses);

    List<ReferralAttributionEntity> findAllByOrderByCreatedAtDesc();
}
