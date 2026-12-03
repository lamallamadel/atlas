package com.example.backend.integrations;

import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.integrations.WhatsAppMetaClient.MetaCheckException;
import com.example.backend.integrations.WhatsAppMetaClient.PhoneNumber;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Configuration WhatsApp Business saisie par l'administrateur de l'agence (lot 3 bis).
 *
 * <ul>
 *   <li>Les secrets (jeton d'accès, clé secrète de l'application, jeton de vérification) sont
 *       chiffrés en base et ne sortent jamais du serveur, sauf le jeton de vérification, généré par
 *       Atlas pour être collé dans Meta.
 *   <li>Rien n'est enregistré sans que Meta confirme le numéro avec le jeton : une configuration
 *       cassée ne peut pas passer pour « connectée ».
 *   <li>Un numéro ne peut être relié qu'à une seule agence : les messages reçus sont rattachés à
 *       l'agence par l'identifiant du numéro.
 * </ul>
 */
@Service
public class WhatsAppConfigService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppConfigService.class);

    private static final Pattern META_ID = Pattern.compile("^\\d{5,30}$");
    private static final Pattern APP_SECRET = Pattern.compile("^[0-9a-fA-F]{32}$");

    public record ConfigView(
            boolean configured,
            boolean enabled,
            String phoneNumberId,
            String businessAccountId,
            String displayPhoneNumber,
            String verifiedName,
            String qualityRating,
            LocalDateTime verifiedAt,
            boolean hasAccessToken,
            boolean hasAppSecret,
            String webhookUrl,
            String verifyToken,
            LocalDateTime updatedAt) {}

    /** Champs secrets vides ou absents : inchangés. */
    public record ConfigUpdate(
            String phoneNumberId, String businessAccountId, String accessToken, String appSecret) {}

    private final WhatsAppProviderConfigRepository configs;
    private final WhatsAppMetaClient meta;
    private final OrgScope orgScope;
    private final String webhookUrl;

    public WhatsAppConfigService(
            WhatsAppProviderConfigRepository configs,
            WhatsAppMetaClient meta,
            OrgScope orgScope,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String publicBaseUrl) {
        this.configs = configs;
        this.meta = meta;
        this.orgScope = orgScope;
        this.webhookUrl = publicBaseUrl.replaceAll("/+$", "") + "/api/v1/webhooks/whatsapp/inbound";
    }

    @Transactional(readOnly = true)
    public ConfigView view() {
        requireAdmin();
        return view(configs.findByOrgId(TenantContext.getOrgId()).orElse(null));
    }

    @Transactional
    public ConfigView save(ConfigUpdate update) {
        requireAdmin();
        String orgId = TenantContext.getOrgId();
        WhatsAppProviderConfig config = configs.findByOrgId(orgId).orElse(null);
        boolean creating = config == null;

        String phoneNumberId = metaId(update.phoneNumberId(), "L'identifiant du numéro", true);
        String businessAccountId =
                metaId(
                        update.businessAccountId(),
                        "L'identifiant du compte WhatsApp Business",
                        false);
        String accessToken = token(update.accessToken());
        String appSecret = appSecret(update.appSecret());
        if (creating && accessToken == null) {
            throw badRequest("Collez le jeton d'accès permanent de Meta.");
        }
        if (creating && appSecret == null) {
            throw badRequest("Collez la clé secrète de l'application Meta.");
        }
        requireNumberFree(orgId, phoneNumberId);

        String tokenToCheck = accessToken != null ? accessToken : config.getApiKeyEncrypted();
        PhoneNumber number = check(phoneNumberId, tokenToCheck);

        if (creating) {
            config = new WhatsAppProviderConfig();
            config.setOrgId(orgId);
            config.setEnabled(true);
            config.setApiSecretEncrypted(IntegrationsService.newToken());
        }
        config.setPhoneNumberId(phoneNumberId);
        config.setBusinessAccountId(businessAccountId);
        if (accessToken != null) {
            config.setApiKeyEncrypted(accessToken);
        }
        if (appSecret != null) {
            config.setWebhookSecretEncrypted(appSecret);
        }
        if (config.getApiSecretEncrypted() == null || config.getApiSecretEncrypted().isBlank()) {
            config.setApiSecretEncrypted(IntegrationsService.newToken());
        }
        apply(config, number);
        log.info("Configuration WhatsApp enregistrée pour l'agence {}", orgId);
        return view(configs.save(config));
    }

    /** Nouveau contrôle auprès de Meta avec le jeton enregistré. */
    @Transactional
    public ConfigView test() {
        requireAdmin();
        WhatsAppProviderConfig config = require();
        PhoneNumber number = check(config.getPhoneNumberId(), config.getApiKeyEncrypted());
        apply(config, number);
        return view(configs.save(config));
    }

    @Transactional
    public ConfigView setEnabled(boolean enabled) {
        requireAdmin();
        WhatsAppProviderConfig config = require();
        if (enabled) {
            requireNumberFree(config.getOrgId(), config.getPhoneNumberId());
        }
        config.setEnabled(enabled);
        return view(configs.save(config));
    }

    @Transactional
    public ConfigView delete() {
        requireAdmin();
        configs.findByOrgId(TenantContext.getOrgId()).ifPresent(configs::delete);
        log.info("Configuration WhatsApp supprimée pour l'agence {}", TenantContext.getOrgId());
        return view(null);
    }

    /**
     * Jeton de vérification présenté par Meta lors de l'abonnement au webhook : vrai s'il est celui
     * d'une agence dont la configuration est active. Comparaison en temps constant.
     */
    @Transactional(readOnly = true)
    public boolean isKnownVerifyToken(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        byte[] candidate = token.getBytes(StandardCharsets.UTF_8);
        List<WhatsAppProviderConfig> all = orgScope.unfiltered(configs::findAll);
        boolean found = false;
        for (WhatsAppProviderConfig c : all) {
            String expected = c.getApiSecretEncrypted();
            if (Boolean.TRUE.equals(c.getEnabled())
                    && expected != null
                    && MessageDigest.isEqual(
                            candidate, expected.getBytes(StandardCharsets.UTF_8))) {
                found = true;
            }
        }
        return found;
    }

    // ── Interne ───────────────────────────────────────────────────────────────

    private PhoneNumber check(String phoneNumberId, String accessToken) {
        try {
            return meta.phoneNumber(phoneNumberId, accessToken);
        } catch (MetaCheckException e) {
            throw badRequest(e.getMessage());
        }
    }

    private static void apply(WhatsAppProviderConfig config, PhoneNumber number) {
        config.setDisplayPhoneNumber(number.displayPhoneNumber());
        config.setVerifiedName(number.verifiedName());
        config.setQualityRating(number.qualityRating());
        config.setVerifiedAt(LocalDateTime.now());
    }

    /** Un numéro actif ne sert qu'une agence (les messages reçus sont routés par ce numéro). */
    private void requireNumberFree(String orgId, String phoneNumberId) {
        boolean taken =
                orgScope.unfiltered(() -> configs.findByPhoneNumberId(phoneNumberId)).stream()
                        .anyMatch(c -> !orgId.equals(c.getOrgId()));
        if (taken) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ce numéro WhatsApp est déjà relié à une autre agence sur Atlas.");
        }
    }

    private WhatsAppProviderConfig require() {
        return configs.findByOrgId(TenantContext.getOrgId())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "WhatsApp n'est pas configuré."));
    }

    private ConfigView view(WhatsAppProviderConfig c) {
        if (c == null) {
            return new ConfigView(
                    false,
                    false,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    false,
                    false,
                    webhookUrl,
                    null,
                    null);
        }
        return new ConfigView(
                true,
                Boolean.TRUE.equals(c.getEnabled()),
                c.getPhoneNumberId(),
                c.getBusinessAccountId(),
                c.getDisplayPhoneNumber(),
                c.getVerifiedName(),
                c.getQualityRating(),
                c.getVerifiedAt(),
                c.getApiKeyEncrypted() != null && !c.getApiKeyEncrypted().isBlank(),
                c.getWebhookSecretEncrypted() != null && !c.getWebhookSecretEncrypted().isBlank(),
                webhookUrl,
                c.getApiSecretEncrypted(),
                c.getUpdatedAt());
    }

    private static void requireAdmin() {
        if (!AccessPolicy.isAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Seul l'administrateur de l'agence configure WhatsApp (clés secrètes).");
        }
    }

    static String metaId(String value, String what, boolean required) {
        String v = value == null ? "" : value.replaceAll("\\s+", "");
        if (v.isEmpty()) {
            if (required) {
                throw badRequest(what + " est obligatoire.");
            }
            return null;
        }
        if (!META_ID.matcher(v).matches()) {
            throw badRequest(what + " ne contient que des chiffres (copiez-le depuis Meta).");
        }
        return v;
    }

    /** Jeton sans espaces ni retours à la ligne (souvent collés avec lui) ; vide : inchangé. */
    static String token(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.replaceAll("\\s+", "");
        if (v.length() < 20 || v.length() > 1024) {
            throw badRequest("Ce jeton d'accès n'a pas la forme d'un jeton Meta.");
        }
        return v;
    }

    static String appSecret(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        if (!APP_SECRET.matcher(v).matches()) {
            throw badRequest(
                    "La clé secrète de l'application compte 32 caractères (chiffres et lettres a"
                            + " à f).");
        }
        return v.toLowerCase(java.util.Locale.ROOT);
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
