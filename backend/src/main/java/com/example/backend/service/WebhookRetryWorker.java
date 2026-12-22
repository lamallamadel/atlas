package com.example.backend.service;

import com.example.backend.entity.WebhookDeliveryEntity;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookDeliveryRepository;
import com.example.backend.repository.WebhookSubscriptionRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class WebhookRetryWorker {

    private static final Logger logger = LoggerFactory.getLogger(WebhookRetryWorker.class);

    private final WebhookDeliveryRepository deliveryRepository;
    private final WebhookSubscriptionRepository subscriptionRepository;
    private final WebhookService webhookService;

    public WebhookRetryWorker(
            WebhookDeliveryRepository deliveryRepository,
            WebhookSubscriptionRepository subscriptionRepository,
            WebhookService webhookService) {
        this.deliveryRepository = deliveryRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.webhookService = webhookService;
    }

    @Scheduled(fixedDelay = 60000) // Every minute
    public void processRetries() {
        logger.debug("Processing webhook retries");
        deliverDue(WebhookDeliveryEntity.DeliveryStatus.RETRY);
    }

    /**
     * Livraisons mises en file par les événements de l'API publique (SF-20, lot 3.4), toutes les
     * 10 secondes.
     */
    @Scheduled(fixedDelay = 10000)
    public void processPending() {
        deliverDue(WebhookDeliveryEntity.DeliveryStatus.PENDING);
    }

    private void deliverDue(WebhookDeliveryEntity.DeliveryStatus status) {
        List<WebhookDeliveryEntity> due =
                deliveryRepository.findByStatusAndNextRetryAtBefore(
                        status, LocalDateTime.now().plusSeconds(1));

        for (WebhookDeliveryEntity delivery : due) {
            subscriptionRepository
                    .findById(delivery.getSubscriptionId())
                    // Un abonnement en pause ou désactivé ne reçoit rien ; ses livraisons
                    // attendent qu'il soit réactivé.
                    .filter(
                            subscription ->
                                    subscription.getStatus()
                                            == WebhookSubscriptionEntity.WebhookStatus.ACTIVE)
                    .ifPresent(
                            subscription -> {
                                logger.info(
                                        "Retrying webhook delivery {} for subscription {}",
                                        delivery.getId(),
                                        subscription.getId());
                                webhookService.deliverWebhook(delivery, subscription);
                            });
        }
    }
}
