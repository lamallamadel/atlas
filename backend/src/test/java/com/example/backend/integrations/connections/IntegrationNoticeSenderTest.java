package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.owner.PlatformAlert;
import com.example.backend.owner.PlatformAlertSender;
import com.example.backend.service.NotificationService;
import com.example.backend.service.TeamDirectoryService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Messages de service sur les connexions (SF-15 § 10). */
class IntegrationNoticeSenderTest {

    private final TeamDirectoryService team = mock(TeamDirectoryService.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final PlatformAlertSender mail = mock(PlatformAlertSender.class);
    private final IntegrationNoticeSender sender =
            new IntegrationNoticeSender(team, notifications, mail, "https://afroware.app/");

    @BeforeEach
    void setUp() {
        when(team.team("ORG-A"))
                .thenReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(
                                                "agent-1", "A", "a@agence.ma", "AGENT", true),
                                        new TeamMemberResponse(
                                                "admin-1", "B", "b@agence.ma", "ADMIN", true),
                                        new TeamMemberResponse(
                                                "admin-2", "C", "c@agence.ma", "ADMIN", false)),
                                true));
    }

    private static IntegrationNotice notice(IntegrationNotice.Kind kind, String userId) {
        return new IntegrationNotice(
                kind, "ORG-A", userId, IntegrationProvider.GOOGLE, IntegrationProduct.MAIL);
    }

    @Test
    void aConnectionToReconnectIsToldInAppAndByEmailToItsMember() {
        assertThat(sender.send(notice(IntegrationNotice.Kind.RECONNECT, "agent-1"))).isEqualTo(1);

        verify(notifications)
                .createInAppNotification(
                        eq("ORG-A"),
                        isNull(),
                        eq("agent-1"),
                        eq("Gmail est à reconnecter"),
                        any(),
                        eq("/pro/parametres/integrations?onglet=moi"));
        ArgumentCaptor<PlatformAlert> sent = ArgumentCaptor.forClass(PlatformAlert.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().email()).isEqualTo("a@agence.ma");
        assertThat(sent.getValue().linkUrl())
                .isEqualTo("https://afroware.app/pro/parametres/integrations?onglet=moi");
    }

    @Test
    void anAgencyConnectionIsToldToTheActiveAdmins() {
        assertThat(sender.send(notice(IntegrationNotice.Kind.RECONNECT, null))).isEqualTo(1);
        verify(notifications, times(1))
                .createInAppNotification(
                        eq("ORG-A"),
                        isNull(),
                        eq("admin-1"),
                        any(),
                        any(),
                        eq("/pro/parametres/integrations?onglet=agence"));
    }

    @Test
    void aLateSyncIsToldInAppOnly() {
        sender.send(notice(IntegrationNotice.Kind.DELAYED, "agent-1"));
        verify(notifications)
                .createInAppNotification(any(), any(), eq("agent-1"), any(), any(), any());
        verify(mail, never()).send(any());
    }
}
