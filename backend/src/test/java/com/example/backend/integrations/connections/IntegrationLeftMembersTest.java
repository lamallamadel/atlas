package com.example.backend.integrations.connections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.mandate.OrgScope;
import com.example.backend.service.TeamDirectoryService;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * EX-INT-011 : la tâche horaire ferme les connexions des membres désactivés ou supprimés de
 * l'annuaire, et ne ferme rien sur une liste dont elle ne peut pas être sûre.
 */
class IntegrationLeftMembersTest {

    private static final String ORG = "ORG-DEPARTS";

    private final IntegrationConnectionRepository connections =
            mock(IntegrationConnectionRepository.class);
    private final IntegrationConnectionService service = mock(IntegrationConnectionService.class);
    private final TeamDirectoryService team = mock(TeamDirectoryService.class);
    private final OrgScope orgScope = mock(OrgScope.class);
    private IntegrationMaintenanceScheduler maintenance;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(orgScope.unfiltered(any()))
                .thenAnswer(i -> ((Supplier<Object>) i.getArgument(0)).get());
        when(connections.findOrgIdsWithPersonalTokens()).thenReturn(List.of(ORG));
        when(connections.findUserIdsWithPersonalTokens(ORG))
                .thenReturn(List.of("actif", "desactive", "supprime"));
        when(service.closeMemberConnections(any(), any())).thenReturn(1);
        maintenance =
                new IntegrationMaintenanceScheduler(
                        connections,
                        mock(IntegrationOAuthStateRepository.class),
                        mock(IntegrationEventRepository.class),
                        service,
                        mock(IntegrationTokenService.class),
                        team,
                        orgScope);
    }

    private static TeamMemberResponse member(String userId, boolean enabled) {
        return new TeamMemberResponse(userId, userId, userId + "@agence.ma", "AGENT", enabled);
    }

    @Test
    void disabledAndDeletedMembersLoseTheirConnections() {
        when(team.team(ORG, true))
                .thenReturn(
                        new TeamDirectoryService.Team(
                                List.of(member("actif", true), member("desactive", false)), true));

        assertThat(maintenance.closeLeftMembers()).isEqualTo(2);

        verify(service).closeMemberConnections(ORG, "desactive");
        verify(service).closeMemberConnections(ORG, "supprime");
        verify(service, never()).closeMemberConnections(ORG, "actif");
    }

    @Test
    void nothingIsClosedOnAnUncertainDirectory() {
        // Annuaire de repli (Keycloak injoignable).
        when(team.team(ORG, true))
                .thenReturn(new TeamDirectoryService.Team(List.of(member("actif", true)), false));
        assertThat(maintenance.closeLeftMembers()).isZero();

        // Liste vide.
        when(team.team(ORG, true)).thenReturn(new TeamDirectoryService.Team(List.of(), true));
        assertThat(maintenance.closeLeftMembers()).isZero();

        // Liste peut-être tronquée à une page de l'annuaire.
        List<TeamMemberResponse> page = new ArrayList<>();
        for (int i = 0; i < IntegrationMaintenanceScheduler.DIRECTORY_PAGE; i++) {
            page.add(member("membre-" + i, true));
        }
        when(team.team(ORG, true)).thenReturn(new TeamDirectoryService.Team(page, true));
        assertThat(maintenance.closeLeftMembers()).isZero();

        verify(service, never()).closeMemberConnections(any(), any());
    }

    @Test
    void theMemberWhoLinkedAnAgencyAccountIsCaughtWhenHeLeaves_R_INT_02() {
        when(connections.findOrgIdsWithPersonalTokens()).thenReturn(List.of());
        when(connections.findOrgIdsWithLinkedAgencyTokens()).thenReturn(List.of(ORG));
        when(connections.findUserIdsWithPersonalTokens(ORG)).thenReturn(List.of());
        when(connections.findLinkersOfAgencyTokens(ORG)).thenReturn(List.of("ancien-admin"));
        when(team.team(ORG, true))
                .thenReturn(new TeamDirectoryService.Team(List.of(member("actif", true)), true));

        maintenance.closeLeftMembers();

        verify(service).closeMemberConnections(ORG, "ancien-admin");
    }
}
