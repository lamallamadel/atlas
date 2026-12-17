package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UserResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.server.ResponseStatusException;

/** Compte du premier administrateur dans l'annuaire (SF-26, R-PLT-11 et R-PLT-12). */
class KeycloakAgencyAdminDirectoryTest {

    private static final AgencyAdminDirectory.AdminAccount ACCOUNT =
            new AgencyAdminDirectory.AdminAccount("s@a.ma", "Samira", "Bennis", "AG-A");

    private final RealmResource realm = mock(RealmResource.class, RETURNS_DEEP_STUBS);
    private final UserResource user = mock(UserResource.class, RETURNS_DEEP_STUBS);
    private KeycloakAgencyAdminDirectory directory;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void keycloak() {
        Keycloak client = mock(Keycloak.class);
        ObjectProvider<Keycloak> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(client);
        when(client.realm("atlas")).thenReturn(realm);
        when(realm.users().get("kc-1")).thenReturn(user);
        directory = new KeycloakAgencyAdminDirectory(provider, "atlas");
    }

    private void answers(int status) {
        Response response = mock(Response.class);
        when(response.getStatus()).thenReturn(status);
        when(response.getLocation()).thenReturn(URI.create("http://kc/admin/realms/a/users/kc-1"));
        when(realm.users().create(any())).thenReturn(response);
    }

    private static void refused(Runnable call, int status, String code) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        ResponseStatusException.class,
                        e -> {
                            assertThat(e.getStatusCode().value()).isEqualTo(status);
                            assertThat(e.getReason()).startsWith(code);
                        });
    }

    @Test
    void createsAnAccountBoundToTheAgencyWithoutAPassword() {
        answers(201);

        assertThat(directory.create(ACCOUNT)).isEqualTo("kc-1");

        ArgumentCaptor<UserRepresentation> sent = ArgumentCaptor.forClass(UserRepresentation.class);
        verify(realm.users()).create(sent.capture());
        assertThat(sent.getValue().getUsername()).isEqualTo("s@a.ma");
        assertThat(sent.getValue().getAttributes())
                .containsEntry("orgId", List.of("AG-A"))
                .containsEntry("tenant_id", List.of("AG-A"));
        assertThat(sent.getValue().getCredentials()).isNull();
    }

    @Test
    void anExistingAddressOrASilentDirectoryIsSaidPlainly() {
        answers(409);
        refused(() -> directory.create(ACCOUNT), 409, "ACCOUNT_EXISTS");
        answers(500);
        refused(() -> directory.create(ACCOUNT), 503, "DIRECTORY_UNAVAILABLE");
        when(realm.users().create(any())).thenThrow(new ProcessingException("injoignable"));
        refused(() -> directory.create(ACCOUNT), 503, "DIRECTORY_UNAVAILABLE");
        verify(user, never()).remove();
    }

    @Test
    void noAccountRemainsWithoutItsRole() {
        answers(201);
        when(user.roles()).thenThrow(new ProcessingException("coupure"));
        when(realm.roles()).thenThrow(new ProcessingException("coupure"));

        refused(() -> directory.create(ACCOUNT), 503, "DIRECTORY_UNAVAILABLE");
        verify(user).remove();
    }

    @Test
    void theInvitationOnlyLeavesForAMemberOfTheAgency() {
        UserRepresentation member = new UserRepresentation();
        member.setAttributes(Map.of("orgId", List.of("AG-A")));
        when(user.toRepresentation()).thenReturn(member);

        assertThat(directory.sendInvitation("AG-A", "kc-1")).isTrue();
        verify(user).executeActionsEmail(List.of("VERIFY_EMAIL", "UPDATE_PASSWORD"));
        refused(() -> directory.sendInvitation("AG-B", "kc-1"), 404, "USER_NOT_IN_AGENCY");

        doThrow(new ProcessingException("smtp")).when(user).executeActionsEmail(anyList());
        assertThat(directory.sendInvitation("AG-A", "kc-1")).isFalse();

        when(user.toRepresentation()).thenThrow(new NotFoundException());
        refused(() -> directory.sendInvitation("AG-A", "kc-1"), 404, "USER_NOT_IN_AGENCY");
    }
}
