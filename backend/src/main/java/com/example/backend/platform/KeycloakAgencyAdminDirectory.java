package com.example.backend.platform;

import com.example.backend.security.AgencyRole;
import com.example.backend.security.KeycloakAgencyRoles;
import com.example.backend.service.UserService;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Map;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(
        name = "atlas.security.mock-auth-enabled",
        havingValue = "false",
        matchIfMissing = true)
class KeycloakAgencyAdminDirectory implements AgencyAdminDirectory {

    private static final Logger log = LoggerFactory.getLogger(KeycloakAgencyAdminDirectory.class);

    private final ObjectProvider<Keycloak> keycloak;
    private final String realm;

    KeycloakAgencyAdminDirectory(
            ObjectProvider<Keycloak> keycloak,
            @Value("${keycloak.admin.realm:${keycloak.realm:myrealm}}") String realm) {
        this.keycloak = keycloak;
        this.realm = realm;
    }

    @Override
    public String create(AdminAccount account) {
        RealmResource resource = realm();
        UserRepresentation user = new UserRepresentation();
        user.setUsername(account.email());
        user.setEmail(account.email());
        user.setFirstName(account.firstName());
        user.setLastName(account.lastName());
        user.setEnabled(true);
        // Vérifiée par le lien de l'invitation (action VERIFY_EMAIL), pas avant.
        user.setEmailVerified(false);
        user.setAttributes(
                Map.of(
                        "orgId", List.of(account.orgId()),
                        "tenant_id", List.of(account.orgId())));

        String userId;
        try (Response response = resource.users().create(user)) {
            if (response.getStatus() == 409) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "ACCOUNT_EXISTS: un compte existe déjà pour cette adresse e-mail.");
            }
            if (response.getStatus() != 201) {
                log.warn("Création du compte refusée par l'annuaire : {}", response.getStatus());
                throw unavailable();
            }
            String path = response.getLocation().getPath();
            userId = path.substring(path.lastIndexOf('/') + 1);
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Annuaire injoignable : {}", e.getMessage());
            throw unavailable();
        }
        try {
            KeycloakAgencyRoles.setRole(resource, userId, AgencyRole.ADMIN);
        } catch (RuntimeException e) {
            log.error("Rôle ADMIN non attribué au compte {}, compte supprimé", userId, e);
            remove(userId);
            throw unavailable();
        }
        return userId;
    }

    @Override
    public boolean sendInvitation(String orgId, String userId) {
        RealmResource resource = realm();
        try {
            UserRepresentation user = resource.users().get(userId).toRepresentation();
            List<String> orgs =
                    user == null || user.getAttributes() == null
                            ? null
                            : user.getAttributes().get("orgId");
            if (orgs == null || !orgs.contains(orgId)) {
                throw notMember();
            }
        } catch (NotFoundException e) {
            throw notMember();
        } catch (ProcessingException | WebApplicationException e) {
            log.warn("Annuaire injoignable : {}", e.getMessage());
            return false;
        }
        try {
            resource.users().get(userId).executeActionsEmail(UserService.INVITATION_ACTIONS);
            return true;
        } catch (RuntimeException e) {
            log.warn("Invitation non envoyée au compte {} : {}", userId, e.getMessage());
            return false;
        }
    }

    @Override
    public void remove(String userId) {
        try {
            realm().users().get(userId).remove();
        } catch (RuntimeException e) {
            log.error("Compte {} à supprimer à la main dans l'annuaire", userId, e);
        }
    }

    private RealmResource realm() {
        Keycloak client = keycloak.getIfAvailable();
        if (client == null) {
            throw unavailable();
        }
        return client.realm(realm);
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DIRECTORY_UNAVAILABLE: l'annuaire est indisponible, rien n'a été créé.");
    }

    private static ResponseStatusException notMember() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "USER_NOT_IN_AGENCY: utilisateur introuvable dans l'agence.");
    }
}
