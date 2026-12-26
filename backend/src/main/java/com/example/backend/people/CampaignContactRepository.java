package com.example.backend.people;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignContactRepository extends JpaRepository<CampaignContactEntity, Long> {
    boolean existsByContactId(Long contactId);

    Optional<CampaignContactEntity> findByCampaignIdAndContactId(Long campaignId, Long contactId);
}
