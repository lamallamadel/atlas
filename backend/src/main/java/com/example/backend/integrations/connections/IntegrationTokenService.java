package com.example.backend.integrations.connections;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jetons et santé d'une connexion pendant les synchronisations (SF-15 § 5).
 *
 * <ul>
 *   <li>Le jeton d'accès est renouvelé deux minutes avant son échéance (EX-INT-006). Un jeton
 *       d'accès que l'éditeur refuse avant son échéance est renouvelé tout de suite, et l'appel
 *       refait une fois : seul un renouvellement refusé fait passer la connexion à reconnecter.
 *   <li>{@link #check} renouvelle le jeton d'une connexion restée sans appel (entretien quotidien)
 *       : le jeton reste vivant et une autorisation retirée chez l'éditeur se voit sans attendre la
 *       prochaine synchronisation.
 *   <li>Un refus définitif de l'éditeur fait passer la connexion à {@code A_RECONNECTER}, avec une
 *       seule notification (EX-INT-007).
 *   <li>Une erreur passagère met la connexion en pause pour un délai croissant (1, 5, 15, 60 puis
 *       240 minutes), ou le délai demandé par l'éditeur après un 429 s'il est plus long (R-INT-07,
 *       R-INT-08) ; elle ne la fait jamais passer à reconnecter (EX-INT-008). Après 24 h d'échecs
 *       sans succès : {@code EN_ERREUR} et une notification.
 * </ul>
 *
 * Les produits appellent l'éditeur par {@link #call}, qui applique tout cela.
 */
@Service
public class IntegrationTokenService {

    private static final Logger log = LoggerFactory.getLogger(IntegrationTokenService.class);

    static final Duration RENEW_BEFORE = Duration.ofMinutes(2);
    static final List<Duration> BACKOFF =
            List.of(
                    Duration.ofMinutes(1),
                    Duration.ofMinutes(5),
                    Duration.ofMinutes(15),
                    Duration.ofMinutes(60),
                    Duration.ofMinutes(240));
    static final Duration LATE_AFTER = Duration.ofHours(24);

    private final IntegrationConnectors connectors;
    private final IntegrationConnectionRepository connections;
    private final IntegrationEventRepository events;
    private final ApplicationEventPublisher publisher;
    Clock clock = Clock.systemDefaultZone();

    public IntegrationTokenService(
            IntegrationConnectors connectors,
            IntegrationConnectionRepository connections,
            IntegrationEventRepository events,
            ApplicationEventPublisher publisher) {
        this.connectors = connectors;
        this.connections = connections;
        this.events = events;
        this.publisher = publisher;
    }

    /**
     * Appelle l'éditeur avec un jeton valable. Renvoie le résultat, ou vide si la connexion est en
     * pause, à reconnecter ou en panne passagère (l'état est mis à jour et enregistré).
     */
    @Transactional
    public <T> Optional<T> call(IntegrationConnection c, Function<String, T> work) {
        try {
            String before = c.getAccessToken();
            String token = validAccessToken(c);
            T result;
            try {
                result = work.apply(token);
            } catch (IntegrationAuthException rejected) {
                if (c.getRefreshToken() == null || !token.equals(before)) {
                    // Rien à renouveler, ou jeton tout neuf déjà refusé : accès retiré.
                    throw rejected;
                }
                // Jeton d'accès refusé avant son échéance (révoqué, horloge de l'éditeur) : un
                // renouvellement dit si l'autorisation tient toujours (EX-INT-007).
                result = work.apply(renew(c));
            }
            succeeded(c);
            return Optional.ofNullable(result);
        } catch (IntegrationPausedException e) {
            return Optional.empty();
        } catch (IntegrationAuthException e) {
            refused(c, e.getMessage());
            return Optional.empty();
        } catch (IntegrationTransientException e) {
            failed(c, e);
            return Optional.empty();
        }
    }

    /**
     * Jeton d'accès valable, renouvelé au besoin ; lève si la connexion ne peut pas appeler. Sans
     * {@code @Transactional} : appelée par un autre service dans sa transaction (le nettoyage avant
     * une déconnexion), son exception, rattrapée par l'appelant, ne doit pas rendre cette
     * transaction impossible à valider.
     */
    public String validAccessToken(IntegrationConnection c) {
        LocalDateTime now = now();
        if (!c.getStatus().syncs()) {
            throw new IntegrationPausedException("Connexion " + c.getStatus());
        }
        if (c.getNextAttemptAt() != null && c.getNextAttemptAt().isAfter(now)) {
            throw new IntegrationPausedException("En pause jusqu'à " + c.getNextAttemptAt());
        }
        if (c.getAccessToken() != null
                && (c.getTokenExpiresAt() == null
                        || c.getTokenExpiresAt().isAfter(now.plus(RENEW_BEFORE)))) {
            return c.getAccessToken();
        }
        if (c.getRefreshToken() == null) {
            throw new IntegrationAuthException("Pas de jeton de renouvellement.");
        }
        return renew(c);
    }

    /** Renouvelle le jeton d'accès auprès de l'éditeur, quelle que soit son échéance. */
    private String renew(IntegrationConnection c) {
        if (c.getRefreshToken() == null) {
            throw new IntegrationAuthException("Pas de jeton de renouvellement.");
        }
        IntegrationConnector connector =
                connectors
                        .find(c.getProvider(), c.getProduct())
                        .orElseThrow(
                                () ->
                                        new IntegrationTransientException(
                                                "NO_CONNECTOR", "Connecteur absent."));
        IntegrationConnector.Tokens t = connector.refresh(c.getRefreshToken());
        c.storeTokens(t.accessToken(), t.refreshToken(), expiry(now(), t.expiresInSeconds()));
        connections.save(c);
        return c.getAccessToken();
    }

    /** Ce que le contrôle d'une connexion inactive a donné. */
    public enum Check {
        /** Jeton renouvelé chez l'éditeur. */
        RENEWED,
        /** Pas de jeton de renouvellement : l'éditeur a confirmé l'accès en lisant le compte. */
        CONFIRMED,
        /** L'éditeur refuse : la connexion est à reconnecter (une notification). */
        REFUSED,
        /**
         * Panne passagère : rien ne change, le contrôle suivant ou la synchronisation réessaiera.
         */
        UNAVAILABLE,
        /** Rien à contrôler : connexion arrêtée, en pause, ou application sans connecteur. */
        SKIPPED
    }

    /**
     * Contrôle d'une connexion restée sans appel (EX-INT-006, EX-INT-007) : renouvelle son jeton,
     * ou lit le compte relié quand l'éditeur ne donne pas de jeton de renouvellement. Une panne
     * passagère ne compte pas comme un échec de synchronisation : elle ne retarde rien.
     */
    @Transactional
    public Check check(IntegrationConnection c) {
        if (!c.getStatus().syncs() || !c.hasTokens()) {
            return Check.SKIPPED;
        }
        if (c.getNextAttemptAt() != null && c.getNextAttemptAt().isAfter(now())) {
            return Check.SKIPPED;
        }
        Optional<IntegrationConnector> connector =
                connectors
                        .find(c.getProvider(), c.getProduct())
                        .filter(IntegrationConnector::configured);
        if (connector.isEmpty()) {
            return Check.SKIPPED;
        }
        try {
            if (c.getRefreshToken() != null) {
                renew(c);
                return Check.RENEWED;
            }
            connector.get().account(c.getAccessToken());
            return Check.CONFIRMED;
        } catch (IntegrationAuthException e) {
            refused(c, "Contrôle : " + e.getMessage());
            return Check.REFUSED;
        } catch (IntegrationTransientException e) {
            log.info(
                    "Contrôle de l'intégration {} {} remis : {}",
                    c.getProvider(),
                    c.getProduct(),
                    e.code());
            return Check.UNAVAILABLE;
        }
    }

    /** Appel réussi : date de synchronisation, et sortie d'une période d'erreurs. */
    @Transactional
    public void succeeded(IntegrationConnection c) {
        LocalDateTime now = now();
        boolean wasLate = c.getStatus() == ConnectionStatus.EN_ERREUR;
        if (wasLate) {
            c.moveTo(ConnectionStatus.CONNECTEE, now);
        } else {
            c.clearFailures();
        }
        c.setLastSyncAt(now);
        connections.save(c);
        if (wasLate) {
            events.save(IntegrationEvent.of(c, IntegrationEventType.RECOVERED, null));
        }
    }

    /** Refus définitif de l'éditeur : à reconnecter, une seule notification par épisode. */
    @Transactional
    public void refused(IntegrationConnection c, String reason) {
        LocalDateTime now = now();
        if (c.getStatus() == ConnectionStatus.SUSPENDUE
                || c.getStatus() == ConnectionStatus.DECONNECTEE) {
            return;
        }
        c.moveTo(ConnectionStatus.A_RECONNECTER, now);
        boolean notify = c.getReconnectNotifiedAt() == null;
        if (notify) {
            c.markReconnectNotified(now);
        }
        connections.save(c);
        if (notify) {
            events.save(IntegrationEvent.of(c, IntegrationEventType.RECONNECT_REQUIRED, reason));
            publisher.publishEvent(IntegrationNotice.of(IntegrationNotice.Kind.RECONNECT, c));
            log.info(
                    "Intégration {} {} de l'agence {} à reconnecter",
                    c.getProvider(),
                    c.getProduct(),
                    c.getOrgId());
        }
    }

    /** Erreur passagère : pause à délai croissant ; en retard après 24 h d'échecs. */
    @Transactional
    public void failed(IntegrationConnection c, IntegrationTransientException e) {
        LocalDateTime now = now();
        Duration backoff = BACKOFF.get(Math.min(c.getFailureCount(), BACKOFF.size() - 1));
        Duration wait =
                e.retryAfter() != null && e.retryAfter().compareTo(backoff) > 0
                        ? e.retryAfter()
                        : backoff;
        c.recordTransientFailure(e.code(), now, now.plus(wait));
        boolean late =
                c.getStatus() != ConnectionStatus.EN_ERREUR
                        && !c.getFailingSince().plus(LATE_AFTER).isAfter(now);
        if (late) {
            c.moveTo(ConnectionStatus.EN_ERREUR, now);
        }
        connections.save(c);
        if (late) {
            events.save(IntegrationEvent.of(c, IntegrationEventType.SYNC_DELAYED, e.code()));
            publisher.publishEvent(IntegrationNotice.of(IntegrationNotice.Kind.DELAYED, c));
        }
    }

    static LocalDateTime expiry(LocalDateTime now, long expiresInSeconds) {
        return expiresInSeconds <= 0 ? null : now.plusSeconds(Math.max(60, expiresInSeconds));
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
