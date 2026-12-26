package com.example.backend.people;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignContactRepository extends JpaRepository<CampaignContactEntity, Long> {

    boolean existsByContactId(Long contactId);
}
