package com.example.backend.service;

import com.example.backend.dto.QuotaSettingsDto;
import com.example.backend.dto.UserInviteRequest;
import com.example.backend.dto.UserInviteResponse;
import com.example.backend.security.AccessPolicy;
import com.example.backend.security.AgencyRole;
import com.example.backend.security.KeycloakAgencyRoles;
import com.example.backend.util.TenantContext;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import jakarta.ws.rs.core.Response;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.representations.idm.UserRepresentation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    /** Invitation envoyée par Keycloak : vérifier l'adresse, puis choisir un mot de passe. */
    public static final List<String> INVITATION_ACTIONS = List.of("VERIFY_EMAIL", "UPDATE_PASSWORD");

    public static final String INVITED = "INVITED";
    public static final String EMAIL_NOT_SENT = "EMAIL_NOT_SENT";

    /** Nom affiché quand le compte n\'existe plus ou que l\'annuaire ne répond pas. */
    public static final String UNKNOWN_USER = "Utilisateur supprimé";

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final int MAX_CACHE_SIZE = 1000;

    private final Map<String, String> displayNameCache =
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > MAX_CACHE_SIZE;
                }
            };

    private final Keycloak keycloakAdminClient;
    private final CircuitBreaker circuitBreaker;
    private final String keycloakRealm;
    private final OrganizationSettingsService organizationSettingsService;

    public UserService(
            Keycloak keycloakAdminClient,
            CircuitBreaker keycloakCircuitBreaker,
            @Value("${keycloak.admin.realm}") String keycloakRealm,
            OrganizationSettingsService organizationSettingsService) {
        this.keycloakAdminClient = keycloakAdminClient;
        this.circuitBreaker = keycloakCircuitBreaker;
        this.keycloakRealm = keycloakRealm;
        this.organizationSettingsService = organizationSettingsService;
    }

    /**
     * Invite un membre dans l'agence courante : compte Keycloak rattaché à l'agence, rôle d'agence
     * demandé, e-mail de création du mot de passe. L'admin invite tous les rôles, le manager
     * seulement des agents.
     */
    private com.example.backend.billing.SubscriptionService subscriptions;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setSubscriptions(com.example.backend.billing.SubscriptionService subscriptions) {
        this.subscriptions = subscriptions;
    }

    public UserInviteResponse inviteUser(UserInviteRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null || orgId.isBlank()) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AgencyRole role =
                request.getRole() == null || request.getRole().isBlank()
                        ? AgencyRole.AGENT
                        : AgencyRole.parse(request.getRole());
        if (role == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, AgencyRole.EXPECTED);
        }
        AccessPolicy.requireCanInvite(role);

        QuotaSettingsDto quotas = organizationSettingsService.getQuotas(orgId);
        RealmResource realm = keycloakAdminClient.realm(keycloakRealm);
        UsersResource usersResource = realm.users();

        // Lot 5 : utilisateurs compris dans l'abonnement (palier + utilisateurs en plus).
        Integer seats = subscriptions == null ? null : subscriptions.seatLimit(orgId);
        if (seats != null) {
            long active =
                    usersResource.searchByAttributes("orgId:" + orgId).stream()
                            .filter(u -> !Boolean.FALSE.equals(u.isEnabled()))
                            .count();
            if (active >= seats) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "SEATS_FULL: votre abonnement comprend "
                                + seats
                                + " utilisateurs, tous attribués. Ajoutez un utilisateur ou passez au"
                                + " palier supérieur dans Paramètres → Abonnement.");
            }
        }

        if (quotas != null && quotas.getMaxUsers() != null && quotas.getMaxUsers() != -1) {
            long count =
                    usersResource.searchByAttributes("orgId:" + orgId).stream()
                            .filter(u -> !Boolean.FALSE.equals(u.isEnabled()))
                            .count();
            if (count >= quotas.getMaxUsers()) {
                throw new IllegalStateException(
                        "User quota exceeded. Maximum allowed users is "
                                + quotas.getMaxUsers()
                                + ".");
            }
        }

        UserRepresentation user = new UserRepresentation();
        user.setUsername(request.getEmail());
        user.setEmail(request.getEmail());
        user.setFirstName(request.getFirstName());
        user.setLastName(request.getLastName());
        user.setEnabled(true);
        // Vérifiée par le lien de l'invitation (action VERIFY_EMAIL), pas avant.
        user.setEmailVerified(false);
        user.setAttributes(Map.of("orgId", List.of(orgId), "tenant_id", List.of(orgId)));

        String userId;
        try (Response response = usersResource.create(user)) {
            if (response.getStatus() == 409) {
                throw new IllegalStateException("User with this email already exists.");
            }
            if (response.getStatus() != 201) {
                throw new RuntimeException(
                        "Failed to create user in Keycloak, status: " + response.getStatus());
            }
            String path = response.getLocation().getPath();
            userId = path.substring(path.lastIndexOf('/') + 1);
        }

        // Sans rôle, l'invité ne pourrait rien faire : on annule la création si l'attribution
        // échoue.
        try {
            KeycloakAgencyRoles.setRole(realm, userId, role);
        } catch (RuntimeException e) {
            log.error("Failed to grant role {} to invited user {}", role, userId, e);
            try {
                usersResource.get(userId).remove();
            } catch (RuntimeException cleanup) {
                log.warn("Failed to remove half-created user {}", userId, cleanup);
            }
            throw new IllegalStateException(
                    "Could not grant the requested role. User not created.");
        }

        // Sans e-mail parti (SMTP absent ou refusé), le compte existe quand même : la personne
        // choisit son mot de passe par « Mot de passe oublié ». L'écran le dit (EMAIL_NOT_SENT).
        String status = INVITED;
        try {
            usersResource.get(userId).executeActionsEmail(INVITATION_ACTIONS);
        } catch (Exception e) {
            log.warn("Invitation e-mail not sent to user {}: {}", userId, e.getMessage());
            status = EMAIL_NOT_SENT;
        }

        return new UserInviteResponse(userId, request.getEmail(), status, role.name());
    }

    public String getUserDisplayName(String userId) {
        if (userId == null || userId.isBlank()) {
            return "Système";
        }
        // Écriture signée par l'API publique ou l'équipe Atlas : c'est déjà un nom à lire.
        if (userId.contains("«") || AnnoncePublicationService.ATLAS_TEAM.equals(userId)) {
            return userId;
        }

        return displayNameCache.computeIfAbsent(userId, this::fetchUserDisplayName);
    }

    public Map<String, String> getUserDisplayNames(List<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }

        return userIds.stream()
                .distinct()
                .collect(
                        Collectors.toMap(
                                userId -> userId,
                                this::getUserDisplayName,
                                (existing, replacement) -> existing));
    }

    private String fetchUserDisplayName(String userId) {
        if ("system".equalsIgnoreCase(userId)) {
            return "Système";
        }

        Supplier<String> fetchFromKeycloak =
                () -> {
                    try {
                        UserRepresentation user =
                                keycloakAdminClient
                                        .realm(keycloakRealm)
                                        .users()
                                        .get(userId)
                                        .toRepresentation();

                        return buildDisplayName(user);
                    } catch (Exception e) {
                        log.warn(
                                "Failed to fetch user from Keycloak: userId={}, error={}",
                                userId,
                                e.getMessage());
                        throw e;
                    }
                };

        try {
            return circuitBreaker.executeSupplier(fetchFromKeycloak);
        } catch (Exception e) {
            log.error("Circuit breaker fallback triggered for userId={}", userId, e);
            return getFallbackDisplayName(userId);
        }
    }

    private String buildDisplayName(UserRepresentation user) {
        if (user == null) {
            return UNKNOWN_USER;
        }

        String firstName = user.getFirstName();
        String lastName = user.getLastName();
        String email = user.getEmail();

        if (firstName != null && !firstName.isBlank() && lastName != null && !lastName.isBlank()) {
            return firstName.trim() + " " + lastName.trim();
        }

        if (firstName != null && !firstName.isBlank()) {
            return firstName.trim();
        }

        if (lastName != null && !lastName.isBlank()) {
            return lastName.trim();
        }

        if (email != null && !email.isBlank()) {
            return email;
        }

        return UNKNOWN_USER;
    }

    private String getFallbackDisplayName(String userId) {
        if (userId.contains("@")) {
            return userId;
        }

        return UNKNOWN_USER;
    }

    public void clearCache() {
        displayNameCache.clear();
    }

    public int getCacheSize() {
        return displayNameCache.size();
    }
}
