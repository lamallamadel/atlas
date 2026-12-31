package com.example.backend.people;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignSendRepository extends JpaRepository<CampaignSendEntity, Long> {

    List<CampaignSendEntity> findTop20ByCampaignIdOrderByCreatedAtDescIdDesc(Long campaignId);

    Optional<CampaignSendEntity> findFirstByCampaignIdOrderByCreatedAtDescIdDesc(Long campaignId);
}
