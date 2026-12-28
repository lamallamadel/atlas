package com.example.backend.llm;

import com.example.backend.ai.AiSettings;
import com.example.backend.service.WebhookTargets;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Configuration du fournisseur d'IA (SF-29, lot 5). Rien n'est enregistré sans un test réussi
 * auprès du brain ; une erreur laisse l'ancienne configuration en place. Les réponses ne
 * contiennent jamais la clé.
 */
@Service
public class LlmProviderService {

    /** {@code transferAccepted} : l'agence accepte que ses données partent chez ce fournisseur. */
    public record SaveRequest(
            LlmProvider provider,
            String model,
            String baseUrl,
            String apiKey,
            Boolean transferAccepted) {

        /** Sans la clé : une demande journalisée ne doit pas la montrer. */
        @Override
        public String toString() {
            return "SaveRequest[provider=" + provider + ", model=" + model + "]";
        }
    }

    private final LlmProviderConfigRepository repository;
    private final LlmProviderCheckClient checkClient;
    private final AiSettings settings;

    public LlmProviderService(
            LlmProviderConfigRepository repository,
            LlmProviderCheckClient checkClient,
            AiSettings settings) {
        this.repository = repository;
        this.checkClient = checkClient;
        this.settings = settings;
    }

    public Optional<LlmProviderView> current(String orgId) {
        boolean platform = LlmProviderConfig.isPlatform(orgId);
        return repository
                .findByOrgId(orgId)
                .map(c -> view(c, !platform))
                .or(
                        () ->
                                platform
                                        ? Optional.empty()
                                        : repository
                                                .findByOrgId(
                                                        LlmProviderConfig.platformOf(
                                                                settings.of(orgId).region()))
                                                .map(c -> view(c, false)));
    }

    /** Le test d'abord, hors transaction ; l'enregistrement seulement s'il réussit. */
    public LlmProviderView save(String orgId, String actor, SaveRequest req) {
        LlmSelection candidate = candidate(req);
        boolean agency = !LlmProviderConfig.isPlatform(orgId);
        if (LlmProviderConfig.PLATFORM_EUROPE.equals(orgId)
                && candidate.provider() != LlmProvider.MISTRAL) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_EUROPE_PROVIDER");
        }
        if (agency && !Boolean.TRUE.equals(req.transferAccepted())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_TRANSFER_REQUIRED");
        }
        verify(candidate);
        String baseUrl = candidate.baseUrl();
        LlmProviderConfig row = repository.findByOrgId(orgId).orElseGet(LlmProviderConfig::new);
        row.setOrgId(orgId);
        row.setProvider(candidate.provider());
        row.setModel(candidate.model());
        row.setBaseUrl(baseUrl);
        row.setApiKey(candidate.apiKey());
        row.setVerifiedAt(LocalDateTime.now());
        row.setAlertedAt(null);
        row.setTransferAcceptedAt(agency ? LocalDateTime.now() : null);
        row.setUpdatedBy(actor);
        LlmProviderConfig saved = repository.save(row);
        return view(saved, agency);
    }

    /** Test seul, sans rien enregistrer (bouton « Tester »). */
    public void test(SaveRequest req) {
        verify(candidate(req));
    }

    /** Retire la configuration de l'agence : le défaut de la plateforme reprend. */
    @Transactional
    public void resetToDefault(String orgId) {
        repository.findByOrgId(orgId).ifPresent(repository::delete);
    }

    /** Valide la demande et en fait la sélection à tester ; rien n'est écrit. */
    static LlmSelection candidate(SaveRequest req) {
        String key = clean(req.apiKey());
        String model = clean(req.model());
        if (key.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_KEY_REQUIRED");
        }
        // Un caractère invisible ou accentué ne passe pas dans l'en-tête envoyé au fournisseur.
        if (!key.chars().allMatch(c -> c > ' ' && c < 127)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_KEY_INVALID");
        }
        if (model.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_MODEL_REQUIRED");
        }
        String baseUrl = null;
        if (req.provider() == LlmProvider.OPENAI_COMPATIBLE) {
            baseUrl = requireHttps(req.baseUrl());
            if (baseUrl == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_BASE_URL_REQUIRED");
            }
        }
        return new LlmSelection(req.provider(), model, baseUrl, key, true);
    }

    private void verify(LlmSelection candidate) {
        try {
            checkClient.check(candidate);
        } catch (LlmProviderRefusal refusal) {
            throw new ResponseStatusException(refusalStatus(refusal.code()), refusal.code());
        }
    }

    static LlmProviderView view(LlmProviderConfig c, boolean ownedByAgency) {
        return new LlmProviderView(
                c.getProvider(), c.getModel(), c.getBaseUrl(), c.getVerifiedAt(), ownedByAgency);
    }

    /** Une clé collée peut contenir des espaces ou un retour à la ligne : on les retire. */
    static String clean(String raw) {
        return raw == null ? "" : raw.replaceAll("\\s", "");
    }

    /** https public seulement (EX-IAF-006) ; vide si l'adresse n'est pas permise. */
    static String requireHttps(String raw) {
        String url = raw == null ? "" : raw.trim();
        if (url.isEmpty()) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw refused();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null) {
            throw refused();
        }
        if (WebhookTargets.refusal(url, true).isPresent()) {
            throw refused();
        }
        return url;
    }

    private static ResponseStatusException refused() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "LLM_BASE_URL_REFUSED");
    }

    static HttpStatus refusalStatus(String code) {
        return "LLM_UNAVAILABLE".equals(code) || "LLM_UNREACHABLE".equals(code)
                ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.BAD_REQUEST;
    }
}
