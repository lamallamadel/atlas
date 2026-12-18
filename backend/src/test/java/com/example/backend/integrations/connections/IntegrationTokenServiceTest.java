package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.support.FakeIntegrationConnector;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

/** Jetons et santé d'une connexion pendant les synchronisations (SF-15 § 5), sans base. */
class IntegrationTokenServiceTest {

    private final Instant start = Instant.parse("2027-01-10T09:00:00Z");
    private final FakeIntegrationConnector editor = new FakeIntegrationConnector();
    private final IntegrationConnectionRepository connections =
            mock(IntegrationConnectionRepository.class);
    private final IntegrationEventRepository events = mock(IntegrationEventRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private IntegrationTokenService tokens;
    private IntegrationConnection c;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<IntegrationConnector> provider = mock(ObjectProvider.class);
        when(provider.orderedStream()).thenAnswer(i -> java.util.stream.Stream.of(editor));
        tokens =
                new IntegrationTokenService(
                        new IntegrationConnectors(provider), connections, events, publisher);
        at(start);
        when(connections.save(any())).thenAnswer(i -> i.getArgument(0));
        c =
                IntegrationConnection.forUser(
                        "ORG-A",
                        "agent-1",
                        IntegrationProvider.NOTION,
                        IntegrationProduct.NOTES,
                        "compte");
        c.storeTokens("acces", "renouvellement", now().plusHours(1));
        c.moveTo(ConnectionStatus.CONNECTEE, now());
    }

    private void at(Instant instant) {
        tokens.clock = Clock.fixed(instant, ZoneOffset.UTC);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(tokens.clock);
    }

    @Test
    void aValidTokenIsUsedAsIs() {
        assertThat(tokens.call(c, access -> access)).contains("acces");
        assertThat(editor.refreshCalls).isZero();
        assertThat(c.getLastSyncAt()).isEqualTo(now());
    }

    @Test
    void theTokenIsRenewedTwoMinutesBeforeItExpires_EX_INT_006() {
        at(start.plus(Duration.ofMinutes(58)).plusSeconds(1));
        assertThat(tokens.call(c, access -> access)).contains("acces-renouvele-1");
        // L'éditeur n'a pas renvoyé de jeton de renouvellement : l'ancien reste.
        assertThat(c.getRefreshToken()).isEqualTo("renouvellement");
    }

    @Test
    void aRefusedRenewalAsksToReconnectWithASingleNotice_CA_INT_004() {
        at(start.plus(Duration.ofHours(2)));
        editor.refreshFailure = new IntegrationAuthException("invalid_grant");

        assertThat(tokens.call(c, access -> access)).isEmpty();
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.A_RECONNECTER);

        // Les synchronisations suivantes ne rappellent pas l'éditeur et ne renotifient pas.
        assertThat(tokens.call(c, access -> access)).isEmpty();
        tokens.refused(c, "encore");
        assertThat(editor.refreshCalls).isEqualTo(1);

        ArgumentCaptor<Object> published = ArgumentCaptor.forClass(Object.class);
        verify(publisher, times(1)).publishEvent(published.capture());
        assertThat(published.getValue())
                .isEqualTo(IntegrationNotice.of(IntegrationNotice.Kind.RECONNECT, c));
    }

    @Test
    void transientErrorsNeverAskToReconnect_CA_INT_005() {
        for (int i = 0; i < 3; i++) {
            assertThat(
                            tokens.call(
                                    c,
                                    access -> {
                                        throw new IntegrationTransientException(
                                                "HTTP_503", "indisponible");
                                    }))
                    .isEmpty();
            at(c.getNextAttemptAt().toInstant(ZoneOffset.UTC));
        }

        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.getFailureCount()).isEqualTo(3);
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void retriesWaitLongerEachTimeAndTheConnectionPausesMeanwhile() {
        IntegrationTransientException down = new IntegrationTransientException("HTTP_503", "x");
        tokens.failed(c, down);
        assertThat(c.getNextAttemptAt()).isEqualTo(now().plusMinutes(1));
        tokens.failed(c, down);
        assertThat(c.getNextAttemptAt()).isEqualTo(now().plusMinutes(5));

        assertThatThrownBy(() -> tokens.validAccessToken(c))
                .isInstanceOf(IntegrationPausedException.class);
    }

    @Test
    void aRateLimitPausesUntilTheDelayTheEditorAsked_R_INT_08() {
        tokens.failed(
                c, new IntegrationTransientException("HTTP_429", "trop", Duration.ofMinutes(30)));
        assertThat(c.getNextAttemptAt()).isEqualTo(now().plusMinutes(30));
    }

    @Test
    void afterTwentyFourHoursOfFailuresTheSyncIsLateThenRecovers() {
        IntegrationTransientException down = new IntegrationTransientException("HTTP_503", "x");
        tokens.failed(c, down);
        at(start.plus(Duration.ofHours(24)));
        tokens.failed(c, down);

        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.EN_ERREUR);
        verify(publisher).publishEvent(IntegrationNotice.of(IntegrationNotice.Kind.DELAYED, c));

        at(c.getNextAttemptAt().toInstant(ZoneOffset.UTC));
        assertThat(tokens.call(c, access -> "ok")).contains("ok");
        assertThat(c.getStatus()).isEqualTo(ConnectionStatus.CONNECTEE);
        assertThat(c.getFailureCount()).isZero();
    }

    @Test
    void aConnectionThatDoesNotSyncNeverCallsTheEditor() {
        c.moveTo(ConnectionStatus.SUSPENDUE, now());
        assertThat(tokens.call(c, access -> "appel")).isEmpty();
        c.resume(now());
        c.moveTo(ConnectionStatus.DECONNECTEE, now());
        assertThat(tokens.call(c, access -> "appel")).isEqualTo(Optional.empty());
        assertThat(editor.refreshCalls).isZero();
    }
}
