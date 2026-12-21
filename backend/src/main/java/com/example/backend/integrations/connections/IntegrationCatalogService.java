package com.example.backend.integrations.connections;

import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Ce que l'écran Paramètres → Intégrations lit du socle (SF-15 § 8) : le catalogue avec l'état du
 * membre et de l'agence, l'état des connexions des membres pour l'administrateur et le manager
 * (sans compte relié ni contenu, EX-INT-013), et les applications autorisées par l'agence. Aucun
 * jeton ne sort d'ici (EX-INT-005).
 */
@Service
public class IntegrationCatalogService {

    /** État d'une connexion, sans jeton. {@code accountLabel} vide pour la connexion d'autrui. */
    public record ConnectionView(
            Long id,
            ConnectionStatus status,
            LocalDateTime statusSince,
            String accountLabel,
            LocalDateTime lastSyncAt,
            String lastErrorCode,
            List<String> missingScopes) {}

    /** Une application du catalogue, avec la connexion qui compte pour le membre. */
    public record AppView(
            IntegrationProduct product,
            IntegrationProvider provider,
            String label,
            ScopeLevel scope,
            boolean usable,
            boolean suspended,
            boolean earlyAccess,
            boolean tester,
            ConnectionView connection) {}

    public record MemberConnection(
            Long id,
            IntegrationProduct product,
            IntegrationProvider provider,
            ConnectionStatus status,
            LocalDateTime statusSince,
            LocalDateTime lastSyncAt) {}

    public record MemberView(
            String userId,
            String name,
            String role,
            boolean enabled,
            List<MemberConnection> connections) {}

    public record MembersView(
            List<MemberView> members, List<MemberConnection> agency, boolean directoryComplete) {}

    public record SettingView(
            IntegrationProduct product,
            IntegrationProvider provider,
            String label,
            ScopeLevel scope,
            boolean allowed,
            boolean suspended,
            boolean earlyAccess,
            long activeConnections) {}

    private final IntegrationConnectors connectors;
    private final IntegrationAccess access;
    private final IntegrationConnectionRepository connections;
    private final TeamDirectoryService team;

    public IntegrationCatalogService(
            IntegrationConnectors connectors,
            IntegrationAccess access,
            IntegrationConnectionRepository connections,
            TeamDirectoryService team) {
        this.connectors = connectors;
        this.access = access;
        this.connections = connections;
        this.team = team;
    }

    /**
     * Applications que le membre peut voir : celles qu'Atlas sait relier, sauf celles que l'agence
     * interdit (EX-INT-012). Une application d'agence montre la connexion de l'agence.
     */
    @Transactional(readOnly = true)
    public List<AppView> catalog() {
        String orgId = requireOrg();
        String me = CurrentUser.id().orElse(null);
        String email = CurrentUser.email().orElse(null);
        List<IntegrationConnection> mine =
                me == null ? List.of() : connections.findByOrgIdAndUserIdOrderByIdAsc(orgId, me);
        List<IntegrationConnection> agency =
                connections.findByOrgIdAndScopeLevelOrderByIdAsc(orgId, ScopeLevel.ORG);
        List<AppView> apps = new ArrayList<>();
        for (IntegrationConnector connector : offered()) {
            IntegrationProduct product = connector.product();
            IntegrationProvider provider = connector.provider();
            IntegrationAccess.AppAccess a = access.of(orgId, email, provider, product);
            if (!a.allowedByAgency()) {
                continue;
            }
            ScopeLevel scope = IntegrationApps.scopeOf(product);
            List<IntegrationConnection> pool = scope == ScopeLevel.ORG ? agency : mine;
            Optional<IntegrationConnection> c =
                    pool.stream()
                            .filter(x -> x.getProvider() == provider && x.getProduct() == product)
                            .filter(x -> x.getStatus() != ConnectionStatus.DECONNECTEE)
                            .findFirst();
            apps.add(
                    new AppView(
                            product,
                            provider,
                            IntegrationApps.label(provider, product),
                            scope,
                            a.usable(),
                            a.suspended(),
                            a.earlyAccess(),
                            a.tester(),
                            c.map(x -> view(x, connector, true)).orElse(null)));
        }
        return apps;
    }

    /**
     * Pour l'administrateur et le manager : quelles applications chaque membre a reliées, et leur
     * état ; ni compte relié ni contenu (EX-INT-013).
     */
    @Transactional(readOnly = true)
    public MembersView members() {
        String orgId = requireOrg();
        TeamDirectoryService.Team directory = team.team(orgId, true);
        Map<String, List<MemberConnection>> byUser = new LinkedHashMap<>();
        List<MemberConnection> agency = new ArrayList<>();
        for (IntegrationConnection c : connections.findByOrgIdOrderByIdAsc(orgId)) {
            if (c.getStatus() == ConnectionStatus.DECONNECTEE) {
                continue;
            }
            MemberConnection m =
                    new MemberConnection(
                            c.getId(),
                            c.getProduct(),
                            c.getProvider(),
                            c.getStatus(),
                            c.getStatusSince(),
                            c.getLastSyncAt());
            if (c.getScopeLevel() == ScopeLevel.ORG) {
                agency.add(m);
            } else {
                byUser.computeIfAbsent(c.getUserId(), k -> new ArrayList<>()).add(m);
            }
        }
        List<MemberView> members = new ArrayList<>();
        for (TeamMemberResponse t : directory.members()) {
            members.add(
                    new MemberView(
                            t.userId(),
                            t.name(),
                            t.role(),
                            t.enabled(),
                            byUser.getOrDefault(t.userId(), List.of())));
            byUser.remove(t.userId());
        }
        // Connexions d'un membre inconnu de l'annuaire (annuaire de repli, compte supprimé).
        byUser.forEach(
                (userId, list) -> members.add(new MemberView(userId, null, null, true, list)));
        members.sort(
                Comparator.comparing(
                        (MemberView m) -> m.name() == null ? m.userId() : m.name(),
                        String.CASE_INSENSITIVE_ORDER));
        return new MembersView(members, agency, directory.authoritative());
    }

    /** Applications qu'Atlas sait relier, avec le réglage de l'agence (EX-INT-012). */
    @Transactional(readOnly = true)
    public List<SettingView> settings() {
        String orgId = requireOrg();
        List<IntegrationConnection> all = connections.findByOrgIdOrderByIdAsc(orgId);
        List<SettingView> result = new ArrayList<>();
        for (IntegrationConnector connector : offered()) {
            IntegrationProduct product = connector.product();
            IntegrationProvider provider = connector.provider();
            IntegrationAccess.AppAccess a = access.of(orgId, null, provider, product);
            long active =
                    all.stream()
                            .filter(c -> c.getProvider() == provider && c.getProduct() == product)
                            .filter(c -> c.getStatus() != ConnectionStatus.DECONNECTEE)
                            .count();
            result.add(
                    new SettingView(
                            product,
                            provider,
                            IntegrationApps.label(provider, product),
                            IntegrationApps.scopeOf(product),
                            a.allowedByAgency(),
                            a.suspended(),
                            a.earlyAccess(),
                            active));
        }
        return result;
    }

    /** Connexions de l'agence encore ouvertes pour une application (avant de l'interdire). */
    @Transactional(readOnly = true)
    public long activeConnections(IntegrationProvider provider, IntegrationProduct product) {
        return connections
                .findByOrgIdAndProviderAndProduct(requireOrg(), provider, product)
                .stream()
                .filter(c -> c.getStatus() != ConnectionStatus.DECONNECTEE)
                .count();
    }

    private List<IntegrationConnector> offered() {
        return connectors.all().stream()
                .filter(IntegrationConnector::configured)
                .sorted(
                        Comparator.comparing((IntegrationConnector c) -> c.product().ordinal())
                                .thenComparing(c -> c.provider().ordinal()))
                .toList();
    }

    static ConnectionView view(
            IntegrationConnection c, IntegrationConnector connector, boolean withAccount) {
        return new ConnectionView(
                c.getId(),
                c.getStatus(),
                c.getStatusSince(),
                withAccount ? c.getAccountLabel() : null,
                c.getLastSyncAt(),
                c.getLastErrorCode(),
                c.getStatus() == ConnectionStatus.INCOMPLETE
                        ? IntegrationConnectionService.missingScopes(
                                connector.requiredScopes(), c.getGrantedScopes())
                        : List.of());
    }

    private static String requireOrg() {
        String orgId = TenantContext.getOrgId();
        if (orgId == null || orgId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agence absente.");
        }
        return orgId;
    }
}
