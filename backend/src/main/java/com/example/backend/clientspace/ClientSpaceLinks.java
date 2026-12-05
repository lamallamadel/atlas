package com.example.backend.clientspace;

import com.example.backend.entity.ClientAuthToken;
import com.example.backend.repository.ClientAuthTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Liens de l'espace client : un jeton aléatoire de 256 bits, dont la base ne garde que le condensé
 * SHA-256 (recherche) et une copie chiffrée (pour renvoyer le lien au client). Un seul lien actif
 * par dossier ; l'agent peut le retirer.
 */
@Component
public class ClientSpaceLinks {

    private static final SecureRandom RANDOM = new SecureRandom();

    static final String INVALID =
            "Ce lien n'existe pas ou n'est plus valable. Demandez-en un nouveau à votre conseiller.";

    private final ClientAuthTokenRepository tokens;
    private final String baseUrl;
    private final int validityDays;

    public ClientSpaceLinks(
            ClientAuthTokenRepository tokens,
            @Value("${customer-portal.base-url:http://localhost:4200}") String baseUrl,
            @Value("${customer-portal.link-validity-days:90}") int validityDays) {
        this.tokens = tokens;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.validityDays = Math.max(1, validityDays);
    }

    public int validityDays() {
        return validityDays;
    }

    /** Nouveau jeton (43 caractères base64url). */
    public String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String url(String token) {
        return baseUrl + "/espace-client/" + token;
    }

    /** Lien actif du dossier (non retiré, non expiré), le plus récent. */
    public Optional<ClientAuthToken> active(String orgId, Long dossierId) {
        LocalDateTime now = LocalDateTime.now();
        return tokens.findByOrgIdAndDossierIdOrderByCreatedAtDesc(orgId, dossierId).stream()
                .filter(t -> t.getRevokedAt() == null && t.getExpiresAt().isAfter(now))
                .findFirst();
    }

    /** Adresse du lien actif, si la copie chiffrée du jeton est lisible. */
    public Optional<String> activeUrl(String orgId, Long dossierId) {
        return active(orgId, dossierId)
                .map(ClientAuthToken::getTokenEncrypted)
                .filter(t -> t != null && !t.isBlank())
                .map(this::url);
    }

    /** Lien valable correspondant au jeton reçu, sinon 404 (sans dire pourquoi). */
    public ClientAuthToken resolve(String token) {
        if (token == null || token.isBlank() || token.length() > 128) {
            throw invalid();
        }
        LocalDateTime now = LocalDateTime.now();
        return tokens.findByToken(hash(token.trim()))
                .filter(t -> t.getRevokedAt() == null)
                .filter(t -> t.getExpiresAt().isAfter(now))
                .orElseThrow(ClientSpaceLinks::invalid);
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, INVALID);
    }

    public static String hash(String token) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
