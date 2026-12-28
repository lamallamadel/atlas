package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.repository.DossierRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.beans.factory.ObjectProvider;

/** Membres actifs par agence, pour l'écran « Usage des agences » de la plateforme. */
class TeamDirectoryCountsTest {

    private final UsersResource users = mock(UsersResource.class);

    private TeamDirectoryService directory(boolean reachable) {
        Keycloak client = mock(Keycloak.class, RETURNS_DEEP_STUBS);
        when(client.realm(anyString()).users()).thenReturn(users);
        @SuppressWarnings("unchecked")
        ObjectProvider<Keycloak> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(reachable ? client : null);
        return new TeamDirectoryService(provider, mock(DossierRepository.class), "atlas");
    }

    private static UserRepresentation user(String orgId, boolean enabled) {
        UserRepresentation u = new UserRepresentation();
        u.setEnabled(enabled);
        if (orgId != null) {
            u.singleAttribute("orgId", orgId);
        }
        return u;
    }

    @Test
    void countsActiveAccountsOverEveryPage() {
        List<UserRepresentation> full = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            full.add(user("AG-A", true));
        }
        when(users.search(isNull(String.class), eq(0), anyInt(), eq(false))).thenReturn(full);
        when(users.search(isNull(String.class), eq(500), anyInt(), eq(false)))
                .thenReturn(
                        List.of(user("AG-A", false), user("AG-B", true), user(null, true)));

        assertThat(directory(true).activeCounts())
                .contains(Map.of("AG-A", 500L, "AG-B", 1L));
    }

    @Test
    void unreachableDirectoryIsUnknown_notZero() {
        assertThat(directory(false).activeCounts()).isEmpty();

        when(users.search(isNull(String.class), any(Integer.class), anyInt(), eq(false)))
                .thenThrow(new IllegalStateException("annuaire injoignable"));
        assertThat(directory(true).activeCounts()).isEmpty();
    }
}
