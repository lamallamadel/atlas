package com.example.backend.clientspace;

import com.example.backend.deals.DealConversionService;
import com.example.backend.entity.ClientAuthToken;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.people.ContactEntity;
import com.example.backend.repository.ClientAuthTokenRepository;
import com.example.backend.repository.DossierRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Liens de l'espace client : un jeton aléatoire de 256 bits, dont la base ne garde que le condensé
 * SHA-256 (recherche) et une copie chiffrée (pour renvoyer le lien au client). Un lien remis à une
 * personne connue ouvre tous ses dossiers de l'agence ; retirer l'accès coupe tous ses liens.
 */
@Component
public class ClientSpaceLinks {

    private static final SecureRandom RANDOM = new SecureRandom();

    static final String INVALID =
            "Ce lien n'existe pas ou n'est plus valable. Demandez-en un nouveau à votre"
                    + " conseiller.";

    private final ClientAuthTokenRepository tokens;
    private final DossierRepository dossiers;
    private final DealConversionService deals;
    private final String baseUrl;
    private final int validityDays;

    public ClientSpaceLinks(
            ClientAuthTokenRepository tokens,
            DossierRepository dossiers,
            DealConversionService deals,
            @Value("${customer-portal.base-url:http://localhost:4200}") String baseUrl,
            @Value("${customer-portal.link-validity-days:90}") int validityDays) {
        this.tokens = tokens;
        this.dossiers = dossiers;
        this.deals = deals;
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

    /**
     * Liens actifs qui ouvrent ce dossier : le sien d'abord, puis ceux remis à la même personne
     * pour un autre dossier. Le plus récent en tête de chaque groupe.
     */
    public List<ClientAuthToken> opening(Dossier dossier) {
        LocalDateTime now = LocalDateTime.now();
        List<ClientAuthToken> all =
                new ArrayList<>(
                        tokens.findByOrgIdAndDossierIdOrderByCreatedAtDesc(
                                dossier.getOrgId(), dossier.getId()));
        Long person = deals.personOf(dossier);
        if (person != null) {
            tokens.findByOrgIdAndContactIdOrderByCreatedAtDesc(dossier.getOrgId(), person).stream()
                    .filter(t -> !t.getDossierId().equals(dossier.getId()))
                    .filter(this::personConfirmed)
                    .forEach(all::add);
        }
        return all.stream()
                .filter(t -> !t.isCoHolder())
                .filter(t -> t.getRevokedAt() == null && t.getExpiresAt().isAfter(now))
                .toList();
    }

    public Optional<ClientAuthToken> active(Dossier dossier) {
        return opening(dossier).stream().findFirst();
    }

    /** Adresse du lien actif, si la copie chiffrée du jeton est lisible. */
    public Optional<String> activeUrl(Dossier dossier) {
        return active(dossier)
                .map(ClientAuthToken::getTokenEncrypted)
                .filter(t -> t != null && !t.isBlank())
                .map(this::url);
    }

    /**
     * Le dossier du lien est toujours celui de la personne à qui il a été remis. Sinon, l'agent a
     * reconnu quelqu'un d'autre depuis : le lien ne donne plus que son propre dossier.
     */
    public boolean personConfirmed(ClientAuthToken link) {
        return !link.isCoHolder()
                && link.getContactId() != null
                && dossiers.findById(link.getDossierId())
                        .filter(d -> d.getOrgId().equals(link.getOrgId()))
                        .map(deals::personOf)
                        .filter(link.getContactId()::equals)
                        .isPresent();
    }

    /**
     * Dossiers ouverts par le lien : le sien, puis ceux dont la même personne est le client
     * principal. Les affaires perdues des autres dossiers ne sont pas montrées.
     */
    public List<Dossier> dossiersOf(ClientAuthToken link, Dossier home) {
        List<Dossier> all = new ArrayList<>(List.of(home));
        if (personConfirmed(link)) {
            dossiers.findByContact(link.getOrgId(), link.getContactId()).stream()
                    .filter(d -> !d.getId().equals(home.getId()))
                    .filter(d -> d.getStatus() != DossierStatus.LOST)
                    .filter(d -> link.getContactId().equals(deals.personOf(d)))
                    .forEach(all::add);
        }
        return all;
    }

    /** Lien en cours de ce cotitulaire pour ce dossier. */
    public Optional<ClientAuthToken> ofCoHolder(Dossier dossier, Long contactId) {
        LocalDateTime now = LocalDateTime.now();
        return tokens
                .findByOrgIdAndDossierIdOrderByCreatedAtDesc(dossier.getOrgId(), dossier.getId())
                .stream()
                .filter(t -> t.isCoHolder() && contactId.equals(t.getContactId()))
                .filter(t -> t.getRevokedAt() == null && t.getExpiresAt().isAfter(now))
                .findFirst();
    }

    /** Cotitulaire à qui ce lien a été remis ; vide s'il ne l'est plus. */
    public Optional<ContactEntity> coHolder(ClientAuthToken link, Dossier dossier) {
        return deals.coHolders(dossier).stream()
                .filter(c -> c.getId().equals(link.getContactId()))
                .findFirst();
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
