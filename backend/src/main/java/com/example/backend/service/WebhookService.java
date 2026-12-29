package com.example.backend.service;

import com.example.backend.entity.WebhookDeliveryEntity;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.repository.WebhookDeliveryRepository;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

@Service
public class WebhookService {

    private static final Logger logger = LoggerFactory.getLogger(WebhookService.class);
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final WebhookSubscriptionRepository subscriptionRepository;
    private final WebhookDeliveryRepository deliveryRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    public WebhookService(
            WebhookSubscriptionRepository subscriptionRepository,
            WebhookDeliveryRepository deliveryRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper) {
        this.subscriptionRepository = subscriptionRepository;
        this.deliveryRepository = deliveryRepository;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    private com.example.backend.oauthapps.OAuthGrantRepository oauthGrants;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setOauthGrants(com.example.backend.oauthapps.OAuthGrantRepository oauthGrants) {
        this.oauthGrants = oauthGrants;
    }

    /**
     * Un abonnement fait par une application ne livre que ce que son autorisation permet encore de
     * lire (R-OAU-08) : ses accès ont pu être réduits, ou retirés, depuis l'abonnement.
     */
    private boolean mayReceive(WebhookSubscriptionEntity subscription, String eventType) {
        if (subscription.getOauthGrantId() == null || oauthGrants == null) {
            return true;
        }
        return oauthGrants
                .findById(subscription.getOauthGrantId())
                .filter(com.example.backend.oauthapps.OAuthGrant::isActive)
                .filter(
                        g ->
                                g.scopeSet()
                                        .contains(
                                                com.example.backend.publicapi.ApiEvent.scopeOf(
                                                        eventType)))
                .isPresent();
    }

    /** Échecs de livraison à la suite qui mettent un abonnement en pause (SF-20, R-API-07). */
    public static final int PAUSE_AFTER_FAILURES = 50;

    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setEventPublisher(org.springframework.context.ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    /**
     * Met l'événement en file pour chaque abonnement actif de l'agence (SF-20, lot 3.4) : la
     * livraison part avec {@code WebhookRetryWorker}, hors de la requête qui l'a causé.
     */
    @Transactional
    public int enqueue(String orgId, String eventType, Map<String, Object> payload) {
        if (orgId == null || orgId.isBlank()) {
            return 0;
        }
        List<WebhookSubscriptionEntity> subscriptions =
                subscriptionRepository
                        .findByOrgIdAndEventTypeAndStatus(
                                orgId, eventType, WebhookSubscriptionEntity.WebhookStatus.ACTIVE)
                        .stream()
                        .filter(s -> mayReceive(s, eventType))
                        .toList();
        for (WebhookSubscriptionEntity subscription : subscriptions) {
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity();
            delivery.setOrgId(orgId);
            delivery.setSubscriptionId(subscription.getId());
            delivery.setEventType(eventType);
            delivery.setPayload(payload);
            delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.PENDING);
            delivery.setAttemptCount(0);
            delivery.setNextRetryAt(LocalDateTime.now());
            deliveryRepository.save(delivery);
        }
        return subscriptions.size();
    }

    @Transactional
    public WebhookSubscriptionEntity createSubscription(
            String orgId,
            String name,
            String url,
            String eventType,
            String description,
            WebhookSubscriptionEntity.RetryPolicy retryPolicy) {
        WebhookTargets.requireAllowed(url);
        WebhookSubscriptionEntity subscription = new WebhookSubscriptionEntity();
        subscription.setOrgId(orgId);
        subscription.setName(name);
        subscription.setUrl(url);
        subscription.setEventType(eventType);
        subscription.setDescription(description);
        subscription.setSecret(generateSecret());
        subscription.setStatus(WebhookSubscriptionEntity.WebhookStatus.ACTIVE);
        subscription.setRetryPolicy(retryPolicy != null ? retryPolicy : createDefaultRetryPolicy());

        return subscriptionRepository.save(subscription);
    }

    public List<WebhookSubscriptionEntity> getSubscriptionsByOrg(String orgId) {
        return subscriptionRepository.findByOrgId(orgId);
    }

    public Optional<WebhookSubscriptionEntity> getSubscription(Long id, String orgId) {
        return subscriptionRepository.findById(id).filter(sub -> sub.getOrgId().equals(orgId));
    }

    @Transactional
    public void updateSubscriptionStatus(
            Long id, String orgId, WebhookSubscriptionEntity.WebhookStatus status) {
        WebhookSubscriptionEntity sub = ownSubscription(id, orgId);
        if (status == WebhookSubscriptionEntity.WebhookStatus.ACTIVE) {
            sub.setConsecutiveFailures(0);
        }
        sub.setStatus(status);
        subscriptionRepository.save(sub);
    }

    @Transactional
    public void deleteSubscription(Long id, String orgId) {
        subscriptionRepository.delete(ownSubscription(id, orgId));
    }

    /** Abonnement de l'agence, sinon 404 (avant : rien ne se passait et la route disait 204). */
    private WebhookSubscriptionEntity ownSubscription(Long id, String orgId) {
        return subscriptionRepository
                .findById(id)
                .filter(sub -> sub.getOrgId().equals(orgId))
                .orElseThrow(
                        () ->
                                new jakarta.persistence.EntityNotFoundException(
                                        "Webhook introuvable : " + id));
    }

    @Async
    public void triggerWebhook(String eventType, Map<String, Object> payload) {
        triggerWebhookForOrg(com.example.backend.util.TenantContext.getOrgId(), eventType, payload);
    }

    /**
     * Livre l'événement aux abonnements de cette agence seulement. Lot T4 : avant, tous les
     * abonnements actifs à l'événement le recevaient, toutes agences confondues (un client de l'API
     * d'une agence faisait livrer son contenu, signé, aux webhooks des autres). Sans agence, rien
     * n'est livré.
     */
    public void triggerWebhookForOrg(String orgId, String eventType, Map<String, Object> payload) {
        if (orgId == null || orgId.isBlank()) {
            logger.warn("Webhook {} non livré : aucune agence", eventType);
            return;
        }
        List<WebhookSubscriptionEntity> subscriptions =
                subscriptionRepository
                        .findByEventTypeAndStatus(
                                eventType, WebhookSubscriptionEntity.WebhookStatus.ACTIVE)
                        .stream()
                        .filter(sub -> orgId.equals(sub.getOrgId()))
                        .toList();

        for (WebhookSubscriptionEntity subscription : subscriptions) {
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity();
            delivery.setOrgId(subscription.getOrgId());
            delivery.setSubscriptionId(subscription.getId());
            delivery.setEventType(eventType);
            delivery.setPayload(payload);
            delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.PENDING);
            delivery.setAttemptCount(0);

            WebhookDeliveryEntity saved = deliveryRepository.save(delivery);
            deliverWebhook(saved, subscription);
        }
    }

    @Transactional
    protected void deliverWebhook(
            WebhookDeliveryEntity delivery, WebhookSubscriptionEntity subscription) {
        try {
            String payloadJson = objectMapper.writeValueAsString(delivery.getPayload());
            String signature = generateSignature(payloadJson, subscription.getSecret());

            HttpHeaders headers = new HttpHeaders();
            headers.set("Content-Type", "application/json");
            headers.set("X-Webhook-Signature", signature);
            headers.set("X-Webhook-Event", delivery.getEventType());
            headers.set("X-Webhook-Delivery-Id", delivery.getId().toString());

            if (subscription.getHeaders() != null) {
                subscription.getHeaders().forEach(h -> headers.set(h.getName(), h.getValue()));
            }

            HttpEntity<String> request = new HttpEntity<>(payloadJson, headers);

            // Le nom a pu changer d'adresse depuis la création : on revérifie avant d'appeler.
            java.util.Optional<String> refused =
                    WebhookTargets.refusal(subscription.getUrl(), true);
            if (refused.isPresent()) {
                delivery.setAttemptCount(delivery.getAttemptCount() + 1);
                delivery.setLastAttemptAt(LocalDateTime.now());
                delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.FAILED);
                delivery.setErrorMessage(WebhookTargets.REFUSED + " : " + refused.get());
                deliveryRepository.save(delivery);
                countFailure(subscription);
                subscriptionRepository.save(subscription);
                return;
            }

            delivery.setAttemptCount(delivery.getAttemptCount() + 1);
            delivery.setLastAttemptAt(LocalDateTime.now());

            ResponseEntity<String> response =
                    restTemplate.exchange(
                            subscription.getUrl(), HttpMethod.POST, request, String.class);

            delivery.setResponseStatusCode(response.getStatusCode().value());
            delivery.setResponseBody(response.getBody());

            if (response.getStatusCode().is2xxSuccessful()) {
                delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.SUCCESS);
                subscription.setLastSuccessAt(LocalDateTime.now());
                subscription.setSuccessCount(subscription.getSuccessCount() + 1);
                subscription.setFailureCount(0);
                subscription.setConsecutiveFailures(0);
            } else {
                handleFailure(delivery, subscription, "HTTP " + response.getStatusCode());
            }

        } catch (Exception e) {
            logger.error(
                    "Failed to deliver webhook for subscription {}: {}",
                    subscription.getId(),
                    e.getMessage());
            handleFailure(delivery, subscription, e.getMessage());
        }

        deliveryRepository.save(delivery);
        subscription.setLastTriggeredAt(LocalDateTime.now());
        subscriptionRepository.save(subscription);
    }

    private void handleFailure(
            WebhookDeliveryEntity delivery, WebhookSubscriptionEntity subscription, String error) {
        delivery.setErrorMessage(error);
        subscription.setLastFailureAt(LocalDateTime.now());
        subscription.setFailureCount(subscription.getFailureCount() + 1);
        countFailure(subscription);

        WebhookSubscriptionEntity.RetryPolicy retryPolicy = subscription.getRetryPolicy();
        if (delivery.getAttemptCount() < retryPolicy.getMaxRetries()) {
            delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.RETRY);
            int delaySeconds = calculateRetryDelay(delivery.getAttemptCount(), retryPolicy);
            delivery.setNextRetryAt(LocalDateTime.now().plusSeconds(delaySeconds));
        } else {
            delivery.setStatus(WebhookDeliveryEntity.DeliveryStatus.FAILED);
        }
    }

    /**
     * Compte un échec à la suite ; au 50ᵉ, l'abonnement passe en pause et les administrateurs sont
     * prévenus (R-API-07). Une livraison réussie remet le compte à zéro.
     */
    private void countFailure(WebhookSubscriptionEntity subscription) {
        int failures = subscription.getConsecutiveFailures() + 1;
        subscription.setConsecutiveFailures(failures);
        if (failures < PAUSE_AFTER_FAILURES
                || subscription.getStatus() != WebhookSubscriptionEntity.WebhookStatus.ACTIVE) {
            return;
        }
        subscription.setStatus(WebhookSubscriptionEntity.WebhookStatus.PAUSED);
        logger.warn(
                "Abonnement webhook {} mis en pause après {} échecs",
                subscription.getId(),
                failures);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(
                    com.example.backend.mandate.AgencyAlert.forRoles(
                            subscription.getOrgId(),
                            java.util.Set.of("ADMIN"),
                            "Webhook mis en pause",
                            "L'abonnement « "
                                    + subscription.getName()
                                    + " » ("
                                    + subscription.getEventType()
                                    + ") a échoué "
                                    + PAUSE_AFTER_FAILURES
                                    + " fois de suite : il est en pause. Vérifiez l'adresse"
                                    + " appelée, puis réactivez-le dans Accès API.",
                            "/pro/parametres/api"));
        }
    }

    private int calculateRetryDelay(
            int attemptCount, WebhookSubscriptionEntity.RetryPolicy retryPolicy) {
        int baseDelay = retryPolicy.getRetryDelaySeconds();
        if ("exponential".equals(retryPolicy.getBackoffStrategy())) {
            return baseDelay * (int) Math.pow(2, attemptCount - 1);
        }
        return baseDelay;
    }

    public String generateSignature(String payload, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            SecretKeySpec secretKeySpec =
                    new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
            mac.init(secretKeySpec);
            byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new RuntimeException("Failed to generate webhook signature", e);
        }
    }

    public boolean verifySignature(String payload, String signature, String secret) {
        String expectedSignature = generateSignature(payload, secret);
        return expectedSignature.equals(signature);
    }

    public Page<WebhookDeliveryEntity> getDeliveries(
            Long subscriptionId, String orgId, Pageable pageable) {
        return subscriptionRepository
                .findById(subscriptionId)
                .filter(sub -> sub.getOrgId().equals(orgId))
                .map(sub -> deliveryRepository.findBySubscriptionId(subscriptionId, pageable))
                .orElse(Page.empty());
    }

    private String generateSecret() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private WebhookSubscriptionEntity.RetryPolicy createDefaultRetryPolicy() {
        WebhookSubscriptionEntity.RetryPolicy policy = new WebhookSubscriptionEntity.RetryPolicy();
        policy.setMaxRetries(3);
        policy.setRetryDelaySeconds(60);
        policy.setBackoffStrategy("exponential");
        return policy;
    }
}
