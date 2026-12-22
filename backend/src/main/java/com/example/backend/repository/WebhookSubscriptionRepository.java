package com.example.backend.repository;

import com.example.backend.entity.WebhookSubscriptionEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WebhookSubscriptionRepository
        extends JpaRepository<WebhookSubscriptionEntity, Long> {

    List<WebhookSubscriptionEntity> findByOrgId(String orgId);

    /** Abonnements créés par une autorisation d'application (SF-28, EX-OAU-019). */
    List<WebhookSubscriptionEntity> findByOrgIdAndOauthGrantId(String orgId, Long oauthGrantId);

    List<WebhookSubscriptionEntity> findByOrgIdAndStatus(
            String orgId, WebhookSubscriptionEntity.WebhookStatus status);

    List<WebhookSubscriptionEntity> findByEventTypeAndStatus(
            String eventType, WebhookSubscriptionEntity.WebhookStatus status);

    List<WebhookSubscriptionEntity> findByOrgIdAndEventTypeAndStatus(
            String orgId, String eventType, WebhookSubscriptionEntity.WebhookStatus status);

    List<WebhookSubscriptionEntity> findByOrgIdAndCreatedViaOrderByIdAsc(
            String orgId, String createdVia);

    long countByOrgIdAndCreatedVia(String orgId, String createdVia);
}
