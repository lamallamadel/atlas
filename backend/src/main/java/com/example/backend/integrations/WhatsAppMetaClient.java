package com.example.backend.integrations;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

/**
 * Contrôle d'une configuration WhatsApp auprès de Meta : lecture du numéro (Graph API) avec le
 * jeton fourni. Ni le jeton ni la réponse brute ne sont journalisés.
 */
@Component
public class WhatsAppMetaClient {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppMetaClient.class);

    /** Numéro tel que Meta le décrit. */
    public record PhoneNumber(
            String displayPhoneNumber, String verifiedName, String qualityRating) {}

    /** Refus de Meta ou réseau injoignable, avec un message en français pour l'agence. */
    public static class MetaCheckException extends RuntimeException {
        public MetaCheckException(String message) {
            super(message);
        }
    }

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private String baseUrl;

    public WhatsAppMetaClient(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${whatsapp.cloud.api.base-url:https://graph.facebook.com/v25.0}")
                    String baseUrl) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl;
    }

    /** Pour les tests : un faux serveur Graph local. */
    void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    String baseUrl() {
        return baseUrl;
    }

    public PhoneNumber phoneNumber(String phoneNumberId, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        String url =
                baseUrl.replaceAll("/+$", "")
                        + "/"
                        + phoneNumberId
                        + "?fields=display_phone_number,verified_name,quality_rating";
        try {
            ResponseEntity<String> response =
                    restTemplate.exchange(
                            url, HttpMethod.GET, new HttpEntity<>(headers), String.class);
            JsonNode body = objectMapper.readTree(response.getBody());
            String display = text(body, "display_phone_number");
            if (display == null) {
                throw new MetaCheckException(
                        "Meta n'a pas renvoyé de numéro pour cet identifiant : vérifiez"
                                + " l'identifiant du numéro.");
            }
            return new PhoneNumber(
                    display, text(body, "verified_name"), text(body, "quality_rating"));
        } catch (HttpStatusCodeException e) {
            throw new MetaCheckException(explain(e));
        } catch (ResourceAccessException e) {
            log.warn("Meta Graph API injoignable : {}", e.getClass().getSimpleName());
            throw new MetaCheckException(
                    "Meta est injoignable pour le moment : réessayez dans quelques minutes.");
        } catch (MetaCheckException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Réponse de Meta illisible : {}", e.getClass().getSimpleName());
            throw new MetaCheckException("Réponse de Meta illisible : réessayez plus tard.");
        }
    }

    /**
     * Erreurs Graph API les plus courantes (code 190 : jeton ; 100 : identifiant ; 10/200 :
     * droits).
     */
    String explain(HttpStatusCodeException e) {
        int code = -1;
        try {
            code =
                    objectMapper
                            .readTree(e.getResponseBodyAsString())
                            .path("error")
                            .path("code")
                            .asInt(-1);
        } catch (Exception ignored) {
            // corps illisible : on s'en tient au statut HTTP
        }
        log.info(
                "Contrôle WhatsApp refusé par Meta : HTTP {} code {}",
                e.getStatusCode().value(),
                code);
        return switch (code) {
            case 190 ->
                    "Meta refuse le jeton d'accès : il est invalide ou expiré. Créez un jeton permanent d'utilisateur système.";
            case 100 ->
                    "Meta ne trouve pas ce numéro avec ce jeton : vérifiez l'identifiant du numéro.";
            case 10, 200 ->
                    "Le jeton n'a pas les droits sur ce numéro : donnez-lui les autorisations whatsapp_business_messaging et whatsapp_business_management.";
            default ->
                    e.getStatusCode().value() == 401
                            ? "Meta refuse le jeton d'accès : il est invalide ou expiré."
                            : "Meta a refusé le contrôle (erreur "
                                    + e.getStatusCode().value()
                                    + ").";
        };
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isTextual() && !v.asText().isBlank() ? v.asText().trim() : null;
    }
}
