package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Entretien horaire du socle (SF-15) : 30 jours « à reconnecter », nettoyage. */
@BackendE2ETest
class IntegrationMaintenanceBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-INT-M";

    @Autowired private IntegrationMaintenanceScheduler maintenance;
    @Autowired private IntegrationConnectionRepository connections;
    @Autowired private IntegrationEventRepository events;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.example.backend.support.FakeIntegrationConnector editor;

    private IntegrationConnection reconnectingSince(LocalDateTime since, String account) {
        IntegrationConnection c =
                IntegrationConnection.forUser(
                        ORG,
                        "agent-1",
                        IntegrationProvider.NOTION,
                        IntegrationProduct.NOTES,
                        account);
        c.storeTokens("acces", "renouvellement", null);
        c.moveTo(ConnectionStatus.A_RECONNECTER, since);
        return connections.saveAndFlush(c);
    }

    @Test
    void aConnectionToReconnectFor30DaysIsDisconnected_R_INT_06() {
        Long old = reconnectingSince(LocalDateTime.now().minusDays(31), "ancien").getId();
        Long recent = reconnectingSince(LocalDateTime.now().minusDays(29), "recent").getId();

        assertThat(maintenance.expireReconnects()).isEqualTo(1);

        IntegrationConnection expired = connections.findById(old).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(ConnectionStatus.DECONNECTEE);
        assertThat(expired.hasTokens()).isFalse();
        assertThat(events.findByConnectionIdOrderByIdAsc(old))
                .extracting(IntegrationEvent::getEventType)
                .containsExactly(IntegrationEventType.EXPIRED);
        assertThat(connections.findById(recent).orElseThrow().getStatus())
                .isEqualTo(ConnectionStatus.A_RECONNECTER);
    }

    @Test
    void expiredStatesAndAYearOldJournalAreErased() {
        LocalDateTime now = LocalDateTime.now();
        jdbc.update(
                "INSERT INTO integration_oauth_state (org_id, user_id, provider, product,"
                        + " scope_level, state_hash, expires_at, created_at, updated_at) VALUES"
                        + " (?, 'u', 'NOTION', 'NOTES', 'USER', 'perime', ?, ?, ?)",
                ORG,
                Timestamp.valueOf(now.minusDays(1)),
                Timestamp.valueOf(now.minusDays(1)),
                Timestamp.valueOf(now.minusDays(1)));
        jdbc.update(
                "INSERT INTO integration_event (org_id, provider, product, event_type, created_at,"
                        + " updated_at) VALUES (?, 'NOTION', 'NOTES', 'CONNECTED', ?, ?)",
                ORG,
                Timestamp.valueOf(now.minusMonths(13)),
                Timestamp.valueOf(now.minusMonths(13)));

        maintenance.purge();

        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM integration_oauth_state WHERE org_id = ?",
                                Long.class,
                                ORG))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM integration_event WHERE org_id = ?",
                                Long.class,
                                ORG))
                .isZero();
    }

    /** Comme la tâche horaire : sans transaction déjà ouverte. */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void theHourlyCleanupOpensItsOwnTransaction() {
        LocalDateTime yesterday = LocalDateTime.now().minusDays(1);
        jdbc.update(
                "INSERT INTO integration_oauth_state (org_id, user_id, provider, product,"
                        + " scope_level, state_hash, expires_at, created_at, updated_at) VALUES"
                        + " (?, 'u', 'NOTION', 'NOTES', 'USER', 'perime-horaire', ?, ?, ?)",
                ORG,
                Timestamp.valueOf(yesterday),
                Timestamp.valueOf(yesterday),
                Timestamp.valueOf(yesterday));
        try {
            maintenance.hourly();
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM integration_oauth_state WHERE org_id = ?",
                                    Long.class,
                                    ORG))
                    .isZero();
        } finally {
            jdbc.update("DELETE FROM integration_oauth_state WHERE org_id = ?", ORG);
        }
    }

    private IntegrationConnection connected(
            String account, java.time.LocalDateTime expiresAt, ConnectionStatus status) {
        IntegrationConnection c =
                IntegrationConnection.forUser(
                        ORG,
                        "agent-1",
                        IntegrationProvider.NOTION,
                        IntegrationProduct.NOTES,
                        account);
        c.storeTokens("acces", "renouvellement", expiresAt);
        c.moveTo(ConnectionStatus.CONNECTEE, LocalDateTime.now().minusDays(30));
        c.moveTo(status, LocalDateTime.now().minusDays(30));
        return connections.saveAndFlush(c);
    }

    @Test
    void idleConnectionsAreRenewedAndAWithdrawnAccessIsSeen_EX_INT_006_007() {
        editor.reset();
        LocalDateTime now = LocalDateTime.now();
        Long idle = connected("inactif", now.minusDays(8), ConnectionStatus.CONNECTEE).getId();
        Long busy = connected("actif", now.plusMinutes(50), ConnectionStatus.CONNECTEE).getId();
        Long suspended =
                connected("suspendu", now.minusDays(8), ConnectionStatus.SUSPENDUE).getId();

        maintenance.checkIdle();

        IntegrationConnection renewed = connections.findById(idle).orElseThrow();
        assertThat(renewed.getAccessToken()).startsWith("acces-renouvele-");
        assertThat(renewed.getTokenExpiresAt()).isAfter(now);
        assertThat(connections.findById(busy).orElseThrow().getAccessToken()).isEqualTo("acces");
        assertThat(connections.findById(suspended).orElseThrow().getAccessToken())
                .isEqualTo("acces");

        // Autorisation retirée chez l'éditeur depuis : vue au contrôle suivant.
        editor.refreshFailure = new IntegrationAuthException("invalid_grant");
        connections.flush();
        jdbc.update(
                "UPDATE integration_connection SET token_expires_at = ? WHERE id = ?",
                Timestamp.valueOf(now.minusDays(8)),
                idle);
        maintenance.checkIdle();
        IntegrationConnection withdrawn = connections.findById(idle).orElseThrow();
        assertThat(withdrawn.getStatus()).isEqualTo(ConnectionStatus.A_RECONNECTER);
        assertThat(events.findByConnectionIdOrderByIdAsc(idle))
                .extracting(IntegrationEvent::getEventType)
                .contains(IntegrationEventType.RECONNECT_REQUIRED);
        editor.reset();
    }
}
