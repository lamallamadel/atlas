package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.integrations.connections.IntegrationConnectionService;
import com.example.backend.service.TeamAdminService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.service.TeamSettingsService;
import com.example.backend.util.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Un membre désactivé perd tout de suite ses applications reliées (SF-15, EX-INT-011) et ses
 * autorisations d'applications (SF-28, EX-OAU-010).
 */
class TeamControllerIntegrationsTest {

    private final TeamAdminService teamAdmin = mock(TeamAdminService.class);
    private final IntegrationConnectionService integrations =
            mock(IntegrationConnectionService.class);
    private final com.example.backend.oauthapps.OAuthGrantService grants =
            mock(com.example.backend.oauthapps.OAuthGrantService.class);
    private final TeamController controller =
            new TeamController(
                    mock(TeamDirectoryService.class),
                    teamAdmin,
                    mock(TeamSettingsService.class),
                    integrations,
                    grants);

    @BeforeEach
    void setUp() {
        TenantContext.setOrgId("ORG-A");
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void disablingAMemberClosesTheirConnections() {
        when(teamAdmin.setEnabled("ORG-A", "agent-1", false))
                .thenReturn(new TeamMemberResponse("agent-1", "A", "a@x.ma", "AGENT", false));

        assertThat(
                        controller
                                .setEnabled(
                                        "agent-1", new TeamController.EnabledRequest(false))
                                .getStatusCode()
                                .value())
                .isEqualTo(200);
        verify(integrations).closeMemberConnections("ORG-A", "agent-1");
        verify(grants).revokeMember("ORG-A", "agent-1");
    }

    @Test
    void reEnablingAMemberClosesNothing() {
        when(teamAdmin.setEnabled("ORG-A", "agent-1", true))
                .thenReturn(new TeamMemberResponse("agent-1", "A", "a@x.ma", "AGENT", true));

        controller.setEnabled("agent-1", new TeamController.EnabledRequest(true));
        verify(integrations, never()).closeMemberConnections("ORG-A", "agent-1");
        verify(grants, never()).revokeMember("ORG-A", "agent-1");
    }
}
