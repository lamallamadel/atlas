package com.example.backend.integrations.connections;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.mandate.OrgScope;
import com.example.backend.service.TeamDirectoryService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entretien horaire du socle des intégrations :
 *
 * <ul>
 *   <li>une connexion « À reconnecter » depuis 30 jours devient « Déconnectée », jetons effacés
 *       (R-INT-06) ;
 *   <li>les connexions personnelles d'un membre désactivé sont fermées (EX-INT-011), en plus de la
 *       fermeture immédiate faite par l'écran Équipe — un compte désactivé directement dans
 *       Keycloak est ainsi rattrapé dans l'heure ;
 *   <li>les connexions en cours expirées et le journal de plus de 12 mois sont effacés.
 * </ul>
 *
 * Et chaque nuit, le contrôle des connexions restées sans appel depuis 7 jours : jeton renouvelé
 * (il reste vivant chez l'éditeur) et autorisation retirée vue sans attendre une synchronisation
 * (EX-INT-006, EX-INT-007).
 */
@Component
public class IntegrationMaintenanceScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(IntegrationMaintenanceScheduler.class);

    static final int RECONNECT_DAYS = 30;
    static final int JOURNAL_MONTHS = 12;

    /** Taille d'une page de l'annuaire Keycloak : une liste aussi longue peut être tronquée. */
    static final int DIRECTORY_PAGE = 100;

    /** Connexion sans renouvellement ni synchronisation depuis ce délai : contrôlée la nuit. */
    static final int IDLE_DAYS = 7;

    /** Connexions contrôlées par nuit, au plus ; les suivantes passent la nuit d'après. */
    static final int CHECKS_PER_RUN = 500;

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthStateRepository states;
    private final IntegrationEventRepository events;
    private final IntegrationConnectionService service;
    private final IntegrationTokenService tokens;
    private final TeamDirectoryService team;
    private final OrgScope orgScope;
    Clock clock = Clock.systemDefaultZone();

    public IntegrationMaintenanceScheduler(
            IntegrationConnectionRepository connections,
            IntegrationOAuthStateRepository states,
            IntegrationEventRepository events,
            IntegrationConnectionService service,
            IntegrationTokenService tokens,
            TeamDirectoryService team,
            OrgScope orgScope) {
        this.connections = connections;
        this.states = states;
        this.events = events;
        this.service = service;
        this.tokens = tokens;
        this.team = team;
        this.orgScope = orgScope;
    }

    @Scheduled(cron = "${atlas.integrations.maintenance-cron:0 17 * * * *}")
    public void hourly() {
        try {
            expireReconnects();
        } catch (RuntimeException e) {
            log.warn("Intégrations : expiration des connexions en échec : {}", e.getMessage());
        }
        try {
            closeLeftMembers();
        } catch (RuntimeException e) {
            log.warn("Intégrations : fermeture des membres partis en échec : {}", e.getMessage());
        }
        try {
            purge();
        } catch (RuntimeException e) {
            log.warn("Intégrations : nettoyage en échec : {}", e.getMessage());
        }
    }

    @Scheduled(cron = "${atlas.integrations.token-check-cron:0 41 4 * * *}")
    public void nightly() {
        try {
            checkIdle();
        } catch (RuntimeException e) {
            log.warn(
                    "Intégrations : contrôle des connexions inactives en échec : {}",
                    e.getMessage());
        }
    }

    /**
     * EX-INT-006, EX-INT-007 : chaque connexion inactive est contrôlée dans sa propre transaction ;
     * une panne de l'éditeur ne change rien. Renvoie le nombre de connexions passées à reconnecter.
     */
    public int checkIdle() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<IntegrationConnection> idle =
                orgScope.unfiltered(
                        () ->
                                connections.findIdleToCheck(
                                        List.of(
                                                ConnectionStatus.CONNECTEE,
                                                ConnectionStatus.INCOMPLETE,
                                                ConnectionStatus.EN_ERREUR),
                                        now.minusDays(IDLE_DAYS),
                                        now,
                                        PageRequest.of(0, CHECKS_PER_RUN)));
        int refused = 0;
        for (IntegrationConnection c : idle) {
            try {
                if (orgScope.as(c.getOrgId(), () -> tokens.check(c))
                        == IntegrationTokenService.Check.REFUSED) {
                    refused++;
                }
            } catch (RuntimeException e) {
                log.info(
                        "Intégrations : contrôle de la connexion {} remis : {}",
                        c.getId(),
                        e.getMessage());
            }
        }
        return refused;
    }

    /** R-INT-06. Renvoie le nombre de connexions passées à « Déconnectée ». */
    @Transactional
    public int expireReconnects() {
        LocalDateTime now = LocalDateTime.now(clock);
        int expired = 0;
        for (IntegrationConnection c :
                orgScope.unfiltered(
                        () ->
                                connections.findByStatusAndStatusSinceBefore(
                                        ConnectionStatus.A_RECONNECTER,
                                        now.minusDays(RECONNECT_DAYS)))) {
            c.moveTo(ConnectionStatus.DECONNECTEE, now);
            connections.save(c);
            events.save(IntegrationEvent.of(c, IntegrationEventType.EXPIRED, null));
            expired++;
        }
        return expired;
    }

    /**
     * EX-INT-011, pour les comptes désactivés hors de l'écran Équipe ou supprimés de l'annuaire.
     * Une agence dont l'annuaire ne répond pas, ou répond une liste vide ou peut-être tronquée, est
     * laissée pour l'heure suivante : on ne ferme rien sur une liste incomplète.
     */
    public int closeLeftMembers() {
        int closed = 0;
        Set<String> orgs =
                new java.util.TreeSet<>(
                        orgScope.unfiltered(connections::findOrgIdsWithPersonalTokens));
        // R-INT-02 : connexions d'agence reliées par un membre peut-être parti.
        orgs.addAll(orgScope.unfiltered(connections::findOrgIdsWithLinkedAgencyTokens));
        for (String orgId : orgs) {
            TeamDirectoryService.Team members = team.team(orgId, true);
            if (!members.authoritative()
                    || members.members().isEmpty()
                    || members.members().size() >= DIRECTORY_PAGE) {
                continue;
            }
            Set<String> active =
                    members.members().stream()
                            .filter(TeamMemberResponse::enabled)
                            .map(TeamMemberResponse::userId)
                            .collect(Collectors.toSet());
            Set<String> holders =
                    new java.util.TreeSet<>(
                            orgScope.unfiltered(
                                    () -> connections.findUserIdsWithPersonalTokens(orgId)));
            holders.addAll(orgScope.unfiltered(() -> connections.findLinkersOfAgencyTokens(orgId)));
            for (String userId : holders) {
                if (!active.contains(userId)) {
                    closed += service.closeMemberConnections(orgId, userId);
                }
            }
        }
        return closed;
    }

    @Transactional
    public void purge() {
        LocalDateTime now = LocalDateTime.now(clock);
        orgScope.unfiltered(
                () -> {
                    states.deleteExpired(now);
                    events.deleteOlderThan(now.minusMonths(JOURNAL_MONTHS));
                    return null;
                });
    }
}
