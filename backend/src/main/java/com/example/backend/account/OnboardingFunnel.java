package com.example.backend.account;

import com.example.backend.entity.OrganizationEntity;
import com.example.backend.observability.MetricsService;
import com.example.backend.repository.OrganizationRepository;
import io.micrometer.core.instrument.Gauge;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Abandons de la mise en route (docs/PLAN_AUTH_ONBOARDING.md, phase 3) : étapes franchies, et
 * agences créées depuis plus de {@value #AFTER_DAYS} jours dont les coordonnées manquent encore.
 *
 * <p>L'étape {@code PROFILE_PHONE} n'a que le compteur des étapes franchies : la liste des membres
 * est dans Keycloak, Atlas ne sait pas combien d'entre eux ne l'ont pas remplie.
 */
@Component
public class OnboardingFunnel {

    private static final Logger log = LoggerFactory.getLogger(OnboardingFunnel.class);

    static final int AFTER_DAYS = 7;
    static final String DONE = "onboarding_step_done_total";
    static final String AGENCIES = "onboarding_agencies";

    private final OrganizationRepository organizations;
    private final MetricsService metrics;
    private final AtomicLong complete = new AtomicLong();
    private final AtomicLong pending = new AtomicLong();

    public OnboardingFunnel(OrganizationRepository organizations, MetricsService metrics) {
        this.organizations = organizations;
        this.metrics = metrics;
        gauge("complete", complete);
        gauge("pending", pending);
    }

    private void gauge(String state, AtomicLong value) {
        Gauge.builder(AGENCIES, value, AtomicLong::get)
                .tag("state", state)
                .description("Agences de plus de " + AFTER_DAYS + " jours, selon leurs coordonnées")
                .register(metrics.getRegistry());
    }

    /** Étape franchie ; comptée une fois l'enregistrement validé. */
    public void done(String step, String orgId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            count(step, orgId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        count(step, orgId);
                    }
                });
    }

    private void count(String step, String orgId) {
        metrics.counter(DONE, "step", step).increment();
        log.info("ONBOARDING_STEP_DONE step={} org={}", step, orgId);
    }

    /** Au démarrage puis toutes les heures. */
    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${atlas.onboarding.funnel-cron:0 5 * * * *}")
    public void refresh() {
        try {
            LocalDateTime before = LocalDateTime.now(Clock.systemUTC()).minusDays(AFTER_DAYS);
            long total =
                    organizations.countActiveCreatedBefore(OrganizationEntity.TYPE_AGENCY, before);
            long missing =
                    organizations.countWithoutContactCreatedBefore(
                            OrganizationEntity.TYPE_AGENCY, before);
            complete.set(total - missing);
            pending.set(missing);
        } catch (RuntimeException e) {
            log.warn("Suivi de la mise en route non mis à jour", e);
        }
    }
}
