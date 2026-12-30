package com.example.backend.whatsapptemplates;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Modèles de message chez Meta, dans le compte WhatsApp Business de l'agence (jamais un compte
 * commun). Un refus est rendu en français ; ni le jeton ni la réponse brute ne sont journalisés.
 */
@Component
public class MetaTemplateClient {

    private static final Logger log = LoggerFactory.getLogger(MetaTemplateClient.class);
    private static final int MAX_PAGES = 20;

    /** Modèle tel que Meta le décrit. */
    public record Remote(
            String id,
            String name,
            String language,
            TemplateStatus status,
            TemplateCategory category,
            String rejectedReason) {}

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private String baseUrl;

    public MetaTemplateClient(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${whatsapp.cloud.api.base-url:https://graph.facebook.com/v25.0}")
                    String baseUrl) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        setBaseUrl(baseUrl);
    }

    /** Pour les tests : un faux serveur Graph local. */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public String baseUrl() {
        return baseUrl;
    }

    /** Crée le modèle chez Meta et rend son identifiant et son premier état. */
    public Remote create(WhatsAppProviderConfig config, WhatsAppTemplate t) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", t.getName());
        body.put("language", t.getLanguage());
        body.put("category", t.getCategory().name());
        body.put("components", t.getComponents());
        JsonNode answer =
                call(
                        config,
                        HttpMethod.POST,
                        "/" + config.getBusinessAccountId() + "/message_templates",
                        body);
        String id = text(answer, "id");
        if (id == null) {
            throw refused("Meta n'a pas confirmé la réception du modèle : réessayez plus tard.");
        }
        TemplateStatus status = status(text(answer, "status"));
        return new Remote(
                id,
                t.getName(),
                t.getLanguage(),
                status == null ? TemplateStatus.PENDING : status,
                category(text(answer, "category")),
                null);
    }

    /** Remplace le texte d'un modèle déjà connu de Meta, qui le relit. */
    public void edit(
            WhatsAppProviderConfig config, String templateId, List<Map<String, Object>> components) {
        call(config, HttpMethod.POST, "/" + templateId, Map.of("components", components));
    }

    /** Tous les modèles du compte, avec leur état. */
    public List<Remote> list(WhatsAppProviderConfig config) {
        List<Remote> found = new ArrayList<>();
        String after = null;
        for (int page = 0; page < MAX_PAGES; page++) {
            JsonNode answer =
                    call(
                            config,
                            HttpMethod.GET,
                            "/"
                                    + config.getBusinessAccountId()
                                    + "/message_templates?fields=id,name,language,status,category,rejected_reason&limit=100"
                                    + (after == null
                                            ? ""
                                            : "&after="
                                                    + java.net.URLEncoder.encode(
                                                            after,
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)),
                            null);
            for (JsonNode n : answer.path("data")) {
                found.add(
                        new Remote(
                                text(n, "id"),
                                text(n, "name"),
                                text(n, "language"),
                                status(text(n, "status")),
                                category(text(n, "category")),
                                text(n, "rejected_reason")));
            }
            after = text(answer.path("paging").path("cursors"), "after");
            if (after == null || !answer.path("paging").hasNonNull("next")) {
                break;
            }
        }
        return found;
    }

    /** État Atlas d'un état ou d'un événement de Meta ; null s'il ne change rien. */
    public static TemplateStatus status(String meta) {
        if (meta == null) {
            return null;
        }
        return switch (meta.toUpperCase(java.util.Locale.ROOT)) {
            case "APPROVED", "REINSTATED" -> TemplateStatus.APPROVED;
            case "PENDING", "IN_APPEAL" -> TemplateStatus.PENDING;
            case "REJECTED" -> TemplateStatus.REJECTED;
            case "PAUSED", "DISABLED", "LIMIT_EXCEEDED", "ARCHIVED", "LOCKED" ->
                    TemplateStatus.PAUSED;
            default -> null;
        };
    }

    static TemplateCategory category(String meta) {
        for (TemplateCategory c : TemplateCategory.values()) {
            if (c.name().equalsIgnoreCase(meta)) {
                return c;
            }
        }
        return null;
    }

    private JsonNode call(
            WhatsAppProviderConfig config, HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(config.getApiKeyEncrypted().replaceAll("\\s+", ""));
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        try {
            String answer =
                    restTemplate
                            .exchange(
                                    URI.create(baseUrl + path),
                                    method,
                                    new HttpEntity<>(body, headers),
                                    String.class)
                            .getBody();
            return objectMapper.readTree(answer == null ? "{}" : answer);
        } catch (HttpStatusCodeException e) {
            throw refused(explain(e));
        } catch (ResourceAccessException e) {
            log.warn("Meta injoignable (modèles) : {}", e.getClass().getSimpleName());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Meta est injoignable pour le moment : réessayez dans quelques minutes.");
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw refused("Réponse de Meta illisible : réessayez plus tard.");
        }
    }

    /** Refus de Meta le plus courant, en clair. */
    private String explain(HttpStatusCodeException e) {
        int code = -1;
        int sub = -1;
        String user = null;
        try {
            JsonNode error = objectMapper.readTree(e.getResponseBodyAsString()).path("error");
            code = error.path("code").asInt(-1);
            sub = error.path("error_subcode").asInt(-1);
            user = text(error, "error_user_msg");
        } catch (Exception ignored) {
            // corps illisible : on s'en tient au statut HTTP
        }
        log.info(
                "Modèle WhatsApp refusé par Meta : HTTP {} code {}/{}",
                e.getStatusCode().value(),
                code,
                sub);
        if (sub == 2388024) {
            return "Un modèle porte déjà ce nom dans votre compte WhatsApp : changez le titre.";
        }
        return switch (code) {
            case 190 ->
                    "Meta refuse le jeton d'accès de votre agence : il est invalide ou expiré.";
            case 10, 200 ->
                    "Le jeton de votre agence n'a pas le droit de gérer les modèles"
                            + " (whatsapp_business_management).";
            case 4, 80007, 80008 ->
                    "Meta limite le nombre d'envois de modèles : réessayez dans une heure.";
            default ->
                    user != null
                            ? "Meta a refusé ce modèle : " + user
                            : "Meta a refusé ce modèle (erreur " + e.getStatusCode().value() + ").";
        };
    }

    private static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isValueNode() && !v.isNull() && !v.asText().isBlank() ? v.asText().trim() : null;
    }
}
