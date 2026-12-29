package com.example.backend.publicapi;

import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.oauthapps.OAuthScope;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.service.WebhookService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Abonnements créés par un outil avec sa clé (SF-20, lot 3.4, EX-API-013) : Zapier et Make
 * s'abonnent quand un scénario est activé et se désabonnent quand il est coupé. Un outil ne voit et
 * ne supprime que les abonnements créés par l'API ; ceux de l'écran Accès API restent à
 * l'administrateur.
 */
@Service
public class PublicApiWebhookService {

    static final String VIA_API = "API";
    static final int MAX_PER_AGENCY = 100;

    public record SubscribeRequest(String url, String event, String name) {}

    private final WebhookService webhooks;
    private final WebhookSubscriptionRepository subscriptions;

    public PublicApiWebhookService(
            WebhookService webhooks, WebhookSubscriptionRepository subscriptions) {
        this.webhooks = webhooks;
        this.subscriptions = subscriptions;
    }

    /** Crée l'abonnement ; le secret de signature n'est donné qu'ici. */
    @Transactional
    public Map<String, Object> subscribe(String orgId, String keyName, SubscribeRequest request) {
        return subscribe(orgId, keyName, null, null, request);
    }

    /**
     * {@code grantId} et {@code scopes} : autorisation d'application qui s'abonne (SF-28) et ses
     * accès, sinon nuls. Une application ne reçoit que les événements de ce qu'elle peut lire.
     */
    @Transactional
    public Map<String, Object> subscribe(
            String orgId,
            String keyName,
            Long grantId,
            Set<OAuthScope> scopes,
            SubscribeRequest request) {
        if (request == null || request.url() == null || request.url().isBlank()) {
            throw bad("URL_REQUIRED: indiquez l'adresse à appeler (url).");
        }
        String event = request.event() == null ? "" : request.event().trim();
        if (!ApiEvent.TYPES.contains(event)) {
            throw bad("EVENT_UNKNOWN: événements possibles : " + String.join(", ", sorted()));
        }
        if (scopes != null && !scopes.contains(ApiEvent.scopeOf(event))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "OAUTH_SCOPE_REQUIRED: l'événement « "
                            + event
                            + " » demande l'accès « "
                            + ApiEvent.scopeOf(event).value()
                            + " ».");
        }
        if (subscriptions.countByOrgIdAndCreatedVia(orgId, VIA_API) >= MAX_PER_AGENCY) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "WEBHOOK_LIMIT: " + MAX_PER_AGENCY + " abonnements par l'API au plus.");
        }
        String url = request.url().trim();
        if (url.length() > 2048) {
            throw bad("URL_TOO_LONG: 2048 caractères au plus.");
        }
        String name =
                request.name() == null || request.name().isBlank()
                        ? event + " (" + keyName + ")"
                        : request.name().trim();
        if (name.length() > 255) {
            throw bad("NAME_TOO_LONG: 255 caractères au plus.");
        }
        WebhookSubscriptionEntity created;
        try {
            created =
                    webhooks.createSubscription(
                            orgId,
                            name,
                            url,
                            event,
                            grantId == null
                                    ? "Créé par l'API (clé « " + keyName + " »)"
                                    : "Créé par l'application « " + keyName + " »",
                            null);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        created.setCreatedVia(VIA_API);
        created.setOauthGrantId(grantId);
        subscriptions.save(created);
        Map<String, Object> view = view(created);
        view.put("secret", created.getSecret());
        return view;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(String orgId) {
        return subscriptions.findByOrgIdAndCreatedViaOrderByIdAsc(orgId, VIA_API).stream()
                .map(PublicApiWebhookService::view)
                .toList();
    }

    @Transactional
    public void unsubscribe(String orgId, Long id) {
        WebhookSubscriptionEntity sub =
                subscriptions
                        .findById(id)
                        .filter(s -> orgId.equals(s.getOrgId()))
                        .filter(s -> VIA_API.equals(s.getCreatedVia()))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "WEBHOOK_NOT_FOUND: abonnement introuvable."));
        subscriptions.delete(sub);
    }

    private static Map<String, Object> view(WebhookSubscriptionEntity s) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", s.getId());
        view.put("name", s.getName());
        view.put("url", s.getUrl());
        view.put("event", s.getEventType());
        view.put("status", s.getStatus() == null ? null : s.getStatus().name());
        return view;
    }

    private static List<String> sorted() {
        return ApiEvent.TYPES.stream().sorted().toList();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
