package com.example.backend.integrations.connections;

import com.example.backend.mandate.OrgScope;
import com.example.backend.util.CurrentUser;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réglages de l'équipe Atlas sur les applications, pour toutes les agences : suspension
 * (EX-INT-016) et accès anticipé réservé aux testeurs inscrits (EX-INT-015, R-INT-10). Routes
 * {@code SUPER_ADMIN}, inscrites au journal de la plateforme.
 */
@Service
public class IntegrationPlatformService {

    /** Limite fixée par Google pour une application non vérifiée (R-INT-10). */
    static final int MAX_TESTERS = 100;

    public record AppStatusView(
            IntegrationProduct product,
            IntegrationProvider provider,
            String label,
            boolean configured,
            boolean suspended,
            LocalDateTime suspendedAt,
            boolean earlyAccess,
            long testers,
            long providerTesters,
            int maxTesters,
            long activeConnections) {}

    public record TesterView(Long id, String email) {}

    /** Ligne du journal technique : ni jeton, ni compte relié, ni contenu (EX-INT-014). */
    public record EventView(
            Long id,
            LocalDateTime at,
            String orgId,
            String userId,
            IntegrationProduct product,
            IntegrationProvider provider,
            IntegrationEventType type,
            String detail) {}

    private final IntegrationConnectors connectors;
    private final IntegrationAppStatusRepository statuses;
    private final IntegrationTesterRepository testers;
    private final IntegrationConnectionRepository connections;
    private final IntegrationEventRepository events;
    private final OrgScope orgScope;
    Clock clock = Clock.systemDefaultZone();

    public IntegrationPlatformService(
            IntegrationConnectors connectors,
            IntegrationAppStatusRepository statuses,
            IntegrationTesterRepository testers,
            IntegrationConnectionRepository connections,
            IntegrationEventRepository events,
            OrgScope orgScope) {
        this.connectors = connectors;
        this.statuses = statuses;
        this.testers = testers;
        this.connections = connections;
        this.events = events;
        this.orgScope = orgScope;
    }

    @Transactional(readOnly = true)
    public List<AppStatusView> apps() {
        List<AppStatusView> result = new ArrayList<>();
        List<IntegrationConnector> all =
                connectors.all().stream()
                        .sorted(
                                Comparator.comparing(
                                                (IntegrationConnector c) -> c.product().ordinal())
                                        .thenComparing(c -> c.provider().ordinal()))
                        .toList();
        for (IntegrationConnector c : all) {
            IntegrationAppStatus s =
                    statuses.findByProviderAndProduct(c.provider(), c.product()).orElse(null);
            long active =
                    orgScope.unfiltered(() -> live(c.provider(), c.product())).stream().count();
            result.add(
                    new AppStatusView(
                            c.product(),
                            c.provider(),
                            IntegrationApps.label(c.provider(), c.product()),
                            c.configured(),
                            s != null && s.isSuspended(),
                            s == null ? null : s.getSuspendedAt(),
                            s != null && s.isEarlyAccess(),
                            testers.findByProviderAndProductOrderByEmailAsc(
                                            c.provider(), c.product())
                                    .size(),
                            testers.countDistinctEmails(c.provider()),
                            MAX_TESTERS,
                            active));
        }
        return result;
    }

    /**
     * Suspend ou rouvre une application partout : ses connexions passent à {@code SUSPENDUE} (plus
     * aucun appel), puis retrouvent leur état d'avant. Renvoie le nombre de connexions touchées.
     */
    @Transactional
    public int suspend(IntegrationProvider provider, IntegrationProduct product, boolean on) {
        known(provider, product);
        LocalDateTime now = LocalDateTime.now(clock);
        IntegrationAppStatus s = status(provider, product);
        s.suspend(on, by(), now);
        statuses.save(s);
        return orgScope.unfiltered(
                () -> {
                    int touched = 0;
                    for (IntegrationConnection c : live(provider, product)) {
                        boolean changes =
                                on
                                        ? c.getStatus() != ConnectionStatus.SUSPENDUE
                                        : c.getStatus() == ConnectionStatus.SUSPENDUE;
                        if (!changes) {
                            continue;
                        }
                        if (on) {
                            c.moveTo(ConnectionStatus.SUSPENDUE, now);
                        } else {
                            c.resume(now);
                        }
                        connections.save(c);
                        events.save(
                                IntegrationEvent.of(
                                        c,
                                        on
                                                ? IntegrationEventType.SUSPENDED
                                                : IntegrationEventType.RESUMED,
                                        null));
                        touched++;
                    }
                    return touched;
                });
    }

    @Transactional
    public AppStatusView earlyAccess(
            IntegrationProvider provider, IntegrationProduct product, boolean on) {
        known(provider, product);
        IntegrationAppStatus s = status(provider, product);
        s.setEarlyAccess(on, by());
        statuses.save(s);
        return apps().stream()
                .filter(a -> a.provider() == provider && a.product() == product)
                .findFirst()
                .orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<TesterView> testers(IntegrationProvider provider, IntegrationProduct product) {
        return testers.findByProviderAndProductOrderByEmailAsc(provider, product).stream()
                .map(t -> new TesterView(t.getId(), t.getEmail()))
                .toList();
    }

    @Transactional
    public TesterView addTester(
            IntegrationProvider provider, IntegrationProduct product, String email) {
        known(provider, product);
        String normalized = IntegrationTester.normalize(email);
        if (normalized == null || !normalized.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "INVALID_EMAIL: adresse e-mail attendue.");
        }
        if (testers.existsByProviderAndProductAndEmail(provider, product, normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "TESTER_EXISTS: cette adresse est déjà inscrite.");
        }
        // La limite vaut pour l'éditeur (un client OAuth pour toutes ses applications) : une
        // adresse
        // déjà testeuse d'une autre application de l'éditeur ne compte pas deux fois.
        if (!testers.existsByProviderAndEmail(provider, normalized)
                && testers.countDistinctEmails(provider) >= MAX_TESTERS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "TESTER_LIMIT: "
                            + MAX_TESTERS
                            + " testeurs au plus pour "
                            + IntegrationApps.providerLabel(provider)
                            + ", toutes applications comprises, tant que l'éditeur n'a pas vérifié"
                            + " Atlas.");
        }
        IntegrationTester t =
                testers.save(new IntegrationTester(provider, product, normalized, by()));
        return new TesterView(t.getId(), t.getEmail());
    }

    @Transactional
    public void removeTester(IntegrationProvider provider, IntegrationProduct product, Long id) {
        IntegrationTester t =
                testers.findById(id)
                        .filter(x -> x.getProvider() == provider && x.getProduct() == product)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Testeur introuvable."));
        testers.delete(t);
    }

    /** Journal technique, toutes agences, le plus récent d'abord ; filtres facultatifs. */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<EventView> events(
            IntegrationProvider provider,
            IntegrationProduct product,
            String orgId,
            org.springframework.data.domain.Pageable page) {
        String org = orgId == null || orgId.isBlank() ? null : orgId.trim();
        return orgScope.unfiltered(
                () ->
                        events.search(provider, product, org, page)
                                .map(
                                        e ->
                                                new EventView(
                                                        e.getId(),
                                                        e.getCreatedAt(),
                                                        e.getOrgId(),
                                                        e.getUserId(),
                                                        e.getProduct(),
                                                        e.getProvider(),
                                                        e.getEventType(),
                                                        e.getDetail())));
    }

    private List<IntegrationConnection> live(
            IntegrationProvider provider, IntegrationProduct product) {
        return connections.findByProviderAndProductAndStatusNot(
                provider, product, ConnectionStatus.DECONNECTEE);
    }

    private IntegrationAppStatus status(IntegrationProvider provider, IntegrationProduct product) {
        return statuses.findByProviderAndProduct(provider, product)
                .orElseGet(() -> new IntegrationAppStatus(provider, product));
    }

    private void known(IntegrationProvider provider, IntegrationProduct product) {
        if (connectors.find(provider, product).isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "UNKNOWN_INTEGRATION: Atlas ne sait pas relier "
                            + IntegrationApps.label(provider, product)
                            + ".");
        }
    }

    private static String by() {
        return CurrentUser.id().orElse("atlas");
    }
}
