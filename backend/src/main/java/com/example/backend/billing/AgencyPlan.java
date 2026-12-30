package com.example.backend.billing;

import com.example.backend.repository.OrganizationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Niveau et nombre d'utilisateurs qui comptent pour les fonctions et les quotas d'une agence.
 *
 * <ul>
 *   <li>Offre payée (ou résiliée, jusqu'à la fin de sa période) : son niveau et ses sièges.
 *   <li>Essai, ou agence sans ligne : toutes les fonctions ({@link #TRIAL_PLAN}), comme la page
 *       Tarifs le promet (« toutes fonctions comprises »), avec les quotas de {@link
 *       #TRIAL_QUOTA_PLAN} pour {@link #TRIAL_SEATS} utilisateurs. La grille du 2026-12-29 propose
 *       un essai au niveau Agence : à confirmer.
 *   <li>Accès offert ({@code DEMO-}), et toute organisation qui n'est pas facturée (plateforme,
 *       propriétaire, organisation inconnue), comme {@link SubscriptionService#access(String)} :
 *       {@link #COMPLIMENTARY_PLAN}, pour que les démonstrations montrent tout.
 * </ul>
 *
 * Lu à chaque requête protégée par un module : gardé en mémoire {@value #TTL_SECONDS} secondes.
 */
@Component
public class AgencyPlan {

    public static final Plan TRIAL_PLAN = Plan.RESEAU;
    public static final Plan TRIAL_QUOTA_PLAN = Plan.AGENCE;
    public static final int TRIAL_SEATS = 3;
    public static final Plan COMPLIMENTARY_PLAN = Plan.RESEAU;
    public static final int COMPLIMENTARY_SEATS = 30;
    static final long TTL_SECONDS = 30;

    /**
     * Ce qui compte pour l'agence : {@code plan} pour les fonctions, {@code quotaPlan} pour les
     * quotas (différents pendant l'essai seulement) ; {@code paid} = offre choisie et payante.
     */
    public record Effective(Plan plan, int seats, boolean paid, Plan quotaPlan) {
        Effective(Plan plan, int seats, boolean paid) {
            this(plan, seats, paid, plan);
        }

        public PlanLimits limits() {
            return PlanLimits.of(quotaPlan);
        }
    }

    private record Cached(Effective value, Instant until) {}

    private final AgencySubscriptionRepository subscriptions;
    private final BillingSettings settings;
    private final OrganizationRepository organizations;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public AgencyPlan(
            AgencySubscriptionRepository subscriptions,
            BillingSettings settings,
            OrganizationRepository organizations) {
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.organizations = organizations;
    }

    @Transactional(readOnly = true)
    public Effective of(String orgId) {
        if (orgId == null || orgId.isBlank()) {
            return new Effective(COMPLIMENTARY_PLAN, COMPLIMENTARY_SEATS, false);
        }
        Cached c = cache.get(orgId);
        if (c != null && c.until().isAfter(Instant.now())) {
            return c.value();
        }
        Effective e = read(orgId);
        cache.put(orgId, new Cached(e, Instant.now().plus(Duration.ofSeconds(TTL_SECONDS))));
        return e;
    }

    /** Sans le cache : pour un contrôle qui doit suivre un changement d'offre à la seconde. */
    @Transactional(readOnly = true)
    public Effective fresh(String orgId) {
        if (orgId == null || orgId.isBlank()) {
            return new Effective(COMPLIMENTARY_PLAN, COMPLIMENTARY_SEATS, false);
        }
        return read(orgId);
    }

    /** À appeler quand l'offre d'une agence change, pour ne pas attendre la fin du cache. */
    public void forget(String orgId) {
        if (orgId != null) {
            cache.remove(orgId);
        }
    }

    private static Effective trial() {
        return new Effective(TRIAL_PLAN, TRIAL_SEATS, false, TRIAL_QUOTA_PLAN);
    }

    private Effective read(String orgId) {
        AgencySubscriptionEntity s = subscriptions.findByOrgId(orgId).orElse(null);
        if (s == null) {
            boolean billable =
                    !settings.isComplimentaryOrg(orgId)
                            && organizations
                                    .findByOrgId(orgId)
                                    .filter(SubscriptionService::billable)
                                    .isPresent();
            return billable
                    ? trial()
                    : new Effective(COMPLIMENTARY_PLAN, COMPLIMENTARY_SEATS, false);
        }
        if (s.getStatus() == SubscriptionStatus.COMPLIMENTARY) {
            return new Effective(COMPLIMENTARY_PLAN, COMPLIMENTARY_SEATS, false);
        }
        if (s.getPlan() == null) {
            return trial();
        }
        return new Effective(s.getPlan(), Math.max(1, s.getSeats()), true);
    }
}
