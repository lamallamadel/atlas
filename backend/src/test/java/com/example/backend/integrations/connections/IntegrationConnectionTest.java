package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** Cycle de vie d'une connexion (SF-15 § 5), sans base. */
class IntegrationConnectionTest {

    private final LocalDateTime t0 = LocalDateTime.of(2027, 1, 10, 9, 0);

    private IntegrationConnection connected() {
        IntegrationConnection c =
                IntegrationConnection.forUser(
                        "ORG-A",
                        "u-1",
                        IntegrationProvider.GOOGLE,
                        IntegrationProduct.CALENDAR,
                        "agent@exemple.ma");
        c.storeTokens("acces", "renouvellement", t0.plusHours(1));
        c.moveTo(ConnectionStatus.CONNECTEE, t0);
        return c;
    }

    @Test
    void aNewConnectionStartsDisconnectedWithItsScope() {
        IntegrationConnection user =
                IntegrationConnection.forUser(
                        "ORG-A",
                        "u-1",
                        IntegrationProvider.GOOGLE,
                        IntegrationProduct.MAIL,
                        "a@b.ma");
        IntegrationConnection org =
                IntegrationConnection.forOrg(
                        "ORG-A", IntegrationProvider.ODOO, IntegrationProduct.ACCOUNTING, "odoo-1");

        assertThat(user.getStatus()).isEqualTo(ConnectionStatus.DECONNECTEE);
        assertThat(user.getScopeLevel()).isEqualTo(ScopeLevel.USER);
        assertThat(org.getScopeLevel()).isEqualTo(ScopeLevel.ORG);
        assertThat(org.getUserId()).isNull();
    }

    @Test
    void aPersonalConnectionNeedsAMemberAndEveryConnectionAnAccount() {
        assertThatThrownBy(
                        () ->
                                IntegrationConnection.forUser(
                                        "ORG-A",
                                        " ",
                                        IntegrationProvider.GOOGLE,
                                        IntegrationProduct.MAIL,
                                        "a@b.ma"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () ->
                                IntegrationConnection.forOrg(
                                        "ORG-A",
                                        IntegrationProvider.ODOO,
                                        IntegrationProduct.ACCOUNTING,
                                        null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void movingDatesTheStatusOnlyWhenItChanges() {
        IntegrationConnection c = connected();
        c.moveTo(ConnectionStatus.CONNECTEE, t0.plusDays(3));
        assertThat(c.getStatusSince()).isEqualTo(t0);

        c.moveTo(ConnectionStatus.A_RECONNECTER, t0.plusDays(3));
        assertThat(c.getStatusSince()).isEqualTo(t0.plusDays(3));
    }

    @Test
    void disconnectingErasesTheTokens() {
        IntegrationConnection c = connected();
        c.moveTo(ConnectionStatus.DECONNECTEE, t0.plusDays(1));

        assertThat(c.hasTokens()).isFalse();
        assertThat(c.getTokenExpiresAt()).isNull();
    }

    @Test
    void aRefreshWithoutNewRefreshTokenKeepsTheOldOne() {
        IntegrationConnection c = connected();
        c.storeTokens("acces-2", null, t0.plusHours(2));

        assertThat(c.getAccessToken()).isEqualTo("acces-2");
        assertThat(c.getRefreshToken()).isEqualTo("renouvellement");
    }

    @Test
    void transientFailuresAccumulateUntilTheConnectionRecovers() {
        IntegrationConnection c = connected();
        c.recordTransientFailure("HTTP_503", t0.plusMinutes(1), t0.plusMinutes(2));
        c.recordTransientFailure("HTTP_503", t0.plusMinutes(2), t0.plusMinutes(6));

        assertThat(c.getFailureCount()).isEqualTo(2);
        assertThat(c.getFailingSince()).isEqualTo(t0.plusMinutes(1));
        assertThat(c.getNextAttemptAt()).isEqualTo(t0.plusMinutes(6));

        c.moveTo(ConnectionStatus.EN_ERREUR, t0.plusDays(1));
        c.moveTo(ConnectionStatus.CONNECTEE, t0.plusDays(1).plusHours(1));

        assertThat(c.getFailureCount()).isZero();
        assertThat(c.getFailingSince()).isNull();
        assertThat(c.getNextAttemptAt()).isNull();
        assertThat(c.getLastErrorCode()).isNull();
    }

    @Test
    void theReconnectNoticeIsSentOncePerEpisode() {
        IntegrationConnection c = connected();
        c.moveTo(ConnectionStatus.A_RECONNECTER, t0.plusDays(1));
        c.markReconnectNotified(t0.plusDays(1));
        assertThat(c.getReconnectNotifiedAt()).isNotNull();

        c.moveTo(ConnectionStatus.CONNECTEE, t0.plusDays(2));
        assertThat(c.getReconnectNotifiedAt()).isNull();
    }

    @Test
    void aSuspensionByAtlasGivesBackThePreviousStatus() {
        IntegrationConnection c = connected();
        c.moveTo(ConnectionStatus.INCOMPLETE, t0.plusDays(1));
        c.moveTo(ConnectionStatus.SUSPENDUE, t0.plusDays(2));

        assertThat(c.getStatusBeforeSuspension()).isEqualTo(ConnectionStatus.INCOMPLETE);
        assertThat(c.getStatus().syncs()).isFalse();
        assertThat(c.hasTokens()).isTrue();

        c.resume(t0.plusDays(3));
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.INCOMPLETE);
        assertThat(c.getStatusBeforeSuspension()).isNull();
    }

    @Test
    void resumingAConnectionThatIsNotSuspendedChangesNothing() {
        IntegrationConnection c = connected();
        c.resume(t0.plusDays(1));
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.getStatusSince()).isEqualTo(t0);
    }

    @Test
    void onlyLiveStatusesSync() {
        assertThat(ConnectionStatus.CONNECTEE.syncs()).isTrue();
        assertThat(ConnectionStatus.INCOMPLETE.syncs()).isTrue();
        assertThat(ConnectionStatus.EN_ERREUR.syncs()).isTrue();
        assertThat(ConnectionStatus.A_RECONNECTER.syncs()).isFalse();
        assertThat(ConnectionStatus.DECONNECTEE.syncs()).isFalse();
        assertThat(ConnectionStatus.SUSPENDUE.syncs()).isFalse();
    }
}
