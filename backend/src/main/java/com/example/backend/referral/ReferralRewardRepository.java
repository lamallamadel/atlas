package com.example.backend.referral;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralRewardRepository extends JpaRepository<ReferralRewardEntity, Long> {

    Optional<ReferralRewardEntity> findByAttributionId(Long attributionId);

    List<ReferralRewardEntity> findByAttributionIdIn(Collection<Long> attributionIds);

    List<ReferralRewardEntity> findByPartnerIdOrderByCreatedAtAsc(Long partnerId);

    List<ReferralRewardEntity> findByPartnerIdAndTypeAndStatusOrderByAcquiredAtAsc(
            Long partnerId, Referral.RewardType type, Referral.RewardStatus status);

    List<ReferralRewardEntity> findByInvoiceId(Long invoiceId);

    List<ReferralRewardEntity> findByPayoutId(Long payoutId);

    List<ReferralRewardEntity> findByDeductedPayoutId(Long deductedPayoutId);

    List<ReferralRewardEntity> findByTypeOrderByCreatedAtDesc(Referral.RewardType type);

    List<ReferralRewardEntity> findAllByOrderByCreatedAtDesc();
}
