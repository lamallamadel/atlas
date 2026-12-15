package com.example.backend.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Appels à l'API Stripe (formulaire encodé, clé secrète en en-tête). Seuls les appels utiles à
 * l'abonnement : client, page de paiement Checkout, résiliation en fin de période. La clé et les
 * réponses ne sont jamais journalisées.
 */
@Component
public class StripeClient {

    private static final Logger log = LoggerFactory.getLogger(StripeClient.class);

    public record CheckoutSession(String id, String url) {}

    private final BillingSettings settings;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private String baseUrl;

    public StripeClient(BillingSettings settings) {
        this.settings = settings;
        this.baseUrl = settings.stripeBaseUrl();
    }

    /** Pour les tests : serveur Stripe factice. */
    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String createCustomer(String email, String name, String orgId) {
        Map<String, String> p = new LinkedHashMap<>();
        if (email != null) {
            p.put("email", email);
        }
        if (name != null) {
            p.put("name", name);
        }
        p.put("metadata[org_id]", orgId);
        return post("/v1/customers", p).path("id").asText();
    }

    public CheckoutSession createCheckout(Map<String, String> params) {
        JsonNode r = post("/v1/checkout/sessions", params);
        return new CheckoutSession(r.path("id").asText(), r.path("url").asText());
    }

    /**
     * Coupon du prix fondateur : {@code percentOff} % sur les {@code months} premiers prélèvements
     * mensuels, ou sur le premier prélèvement annuel ({@code months} nul).
     */
    public String createFounderCoupon(int percentOff, Integer months) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("percent_off", String.valueOf(percentOff));
        p.put("name", "Prix fondateur Atlas");
        if (months == null) {
            p.put("duration", "once");
        } else {
            p.put("duration", "repeating");
            p.put("duration_in_months", String.valueOf(months));
        }
        return post("/v1/coupons", p).path("id").asText();
    }

    /**
     * Crédit sur le solde client ({@code amountCents} positif, centimes TTC) : Stripe le déduit de
     * la prochaine facture finalisée, après remise et TVA. {@code idempotencyKey} : un même crédit
     * rejoué (webhook renvoyé) n'est compté qu'une fois.
     */
    public void creditCustomerBalance(
            String customerId, long amountCents, String description, String idempotencyKey) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("amount", String.valueOf(-amountCents));
        p.put("currency", settings.stripeCurrency());
        p.put("description", description);
        post("/v1/customers/" + encode(customerId) + "/balance_transactions", p, idempotencyKey);
    }

    public void setCancelAtPeriodEnd(String subscriptionId, boolean cancel) {
        post(
                "/v1/subscriptions/" + encode(subscriptionId),
                Map.of("cancel_at_period_end", String.valueOf(cancel)));
    }

    private JsonNode post(String path, Map<String, String> params) {
        return post(path, params, null);
    }

    private JsonNode post(String path, Map<String, String> params, String idempotencyKey) {
        String key = settings.stripeSecretKey();
        if (key == null) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "CARD_UNAVAILABLE: le paiement par carte n'est pas encore ouvert.");
        }
        String body =
                params.entrySet().stream()
                        .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                        .collect(Collectors.joining("&"));
        HttpRequest.Builder builder =
                HttpRequest.newBuilder(URI.create(baseUrl + path))
                        .timeout(Duration.ofSeconds(20))
                        .header("Authorization", "Bearer " + key)
                        .header("Content-Type", "application/x-www-form-urlencoded");
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode node = json.readTree(response.body());
            if (response.statusCode() >= 400) {
                String message = node.path("error").path("message").asText("erreur inconnue");
                log.warn(
                        "Stripe {} refusé ({})",
                        path.replaceAll("/[a-z]+_[A-Za-z0-9]+", "/…"),
                        response.statusCode());
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "STRIPE_ERROR: Stripe a refusé la demande : " + message);
            }
            return node;
        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "STRIPE_UNREACHABLE: Stripe ne répond pas. Réessayez.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "STRIPE_UNREACHABLE: Stripe ne répond pas. Réessayez.");
        }
    }

    private static String encode(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8);
    }
}
