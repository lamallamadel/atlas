package com.example.backend.integrations.connections;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.mandate.OrgScope;
import com.example.backend.service.TeamDirectoryService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 */
@Component
public class IntegrationMaintenanceScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(IntegrationMaintenanceScheduler.class);

    static final int RECONNECT_DAYS = 30;
    static final int JOURNAL_MONTHS = 12;

    private final IntegrationConnectionRepository connections;
    private final IntegrationOAuthStateRepository states;
    private final IntegrationEventRepository events;
    private final IntegrationConnectionService service;
    private final TeamDirectoryService team;
    private final OrgScope orgScope;
    Clock clock = Clock.systemDefaultZone();

    public IntegrationMaintenanceScheduler(
            IntegrationConnectionRepository connections,
            IntegrationOAuthStateRepository states,
            IntegrationEventRepository events,
            IntegrationConnectionService service,
            TeamDirectoryService team,
            OrgScope orgScope) {
        this.connections = connections;
        this.states = states;
        this.events = events;
        this.service = service;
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
     * EX-INT-011, pour les comptes désactivés hors de l'écran Équipe. Une agence dont l'annuaire ne
     * répond pas est laissée pour l'heure suivante : on ne ferme rien sur une liste incomplète.
     */
    public int closeLeftMembers() {
        int closed = 0;
        for (String orgId : orgScope.unfiltered(connections::findOrgIdsWithPersonalTokens)) {
            TeamDirectoryService.Team members = team.team(orgId, true);
            if (!members.authoritative()) {
                continue;
            }
            Set<String> disabled =
                    members.members().stream()
                            .filter(m -> !m.enabled())
                            .map(TeamMemberResponse::userId)
                            .collect(Collectors.toSet());
            for (String userId : disabled) {
                closed += service.closeMemberConnections(orgId, userId);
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
