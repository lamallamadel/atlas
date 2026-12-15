package com.example.backend.billing;

import com.example.backend.entitlement.SkipFeatureCheck;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Événements Stripe, signés : rien n'est lu sans une signature valide et récente (clé {@code
 * STRIPE_WEBHOOK_SECRET}). Seuls les événements utiles à l'abonnement sont traités ; les autres
 * sont acquittés. À cocher sur le point de terminaison Stripe : checkout.session.completed,
 * invoice.created (mois offerts du parrainage crédités au brouillon de renouvellement),
 * invoice.paid, invoice.payment_failed, customer.subscription.deleted.
 */
@RestController
public class StripeWebhookController {

    private static final Logger log = LoggerFactory.getLogger(StripeWebhookController.class);

    private final SubscriptionService subscriptions;
    private final BillingSettings settings;
    private final ObjectMapper json = new ObjectMapper();

    public StripeWebhookController(SubscriptionService subscriptions, BillingSettings settings) {
        this.subscriptions = subscriptions;
        this.settings = settings;
    }

    @PostMapping("/api/v1/webhooks/stripe")
    @SkipFeatureCheck
    public ResponseEntity<Void> receive(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        String secret = settings.stripeWebhookSecret();
        if (secret == null) {
            return ResponseEntity.status(503).build();
        }
        if (!StripeSignature.valid(payload, signature, secret, Instant.now().getEpochSecond())) {
            log.warn("Événement Stripe refusé : signature absente ou invalide");
            return ResponseEntity.badRequest().build();
        }
        JsonNode event;
        try {
            event = json.readTree(payload);
        } catch (IOException e) {
            return ResponseEntity.badRequest().build();
        }
        String type = event.path("type").asText();
        JsonNode o = event.path("data").path("object");
        switch (type) {
            case "checkout.session.completed" -> {
                if ("subscription".equals(o.path("mode").asText())) {
                    Map<String, String> metadata = new HashMap<>();
                    o.path("metadata")
                            .fields()
                            .forEachRemaining(e -> metadata.put(e.getKey(), e.getValue().asText()));
                    subscriptions.onCheckoutCompleted(
                            text(o, "client_reference_id"),
                            text(o, "customer"),
                            text(o, "subscription"),
                            metadata);
                }
            }
            case "invoice.paid" -> {
                JsonNode period = o.path("lines").path("data").path(0).path("period");
                String subscription = text(o, "subscription");
                if (subscription == null) {
                    subscription =
                            text(o.path("parent").path("subscription_details"), "subscription");
                }
                subscriptions.onInvoicePaid(
                        text(o, "id"),
                        subscription,
                        o.path("amount_paid").asLong(),
                        time(period.path("start").asLong(o.path("period_start").asLong())),
                        time(period.path("end").asLong(o.path("period_end").asLong())));
            }
            case "invoice.created" -> {
                String subscription = text(o, "subscription");
                if (subscription == null) {
                    subscription =
                            text(o.path("parent").path("subscription_details"), "subscription");
                }
                JsonNode period = o.path("lines").path("data").path(0).path("period");
                subscriptions.onInvoiceCreated(
                        text(o, "id"),
                        subscription,
                        text(o, "billing_reason"),
                        text(o, "status"),
                        time(period.path("start").asLong(o.path("period_start").asLong())));
            }
            case "invoice.payment_failed" -> subscriptions.onPaymentFailed(text(o, "subscription"));
            case "customer.subscription.deleted" ->
                    subscriptions.onSubscriptionDeleted(text(o, "id"));
            default -> log.debug("Événement Stripe ignoré : {}", type);
        }
        return ResponseEntity.ok().build();
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? null : v.asText();
    }

    private static LocalDateTime time(long epochSeconds) {
        return LocalDateTime.ofInstant(Instant.ofEpochSecond(epochSeconds), ZoneId.systemDefault());
    }
}
