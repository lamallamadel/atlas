package com.example.backend.support;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * États d'agence pour les fiches d'action (lot T2) : une agence en lecture seule (abonnement échu),
 * un module désactivé. Chaque fiche d'une route d'écriture les utilise pour vérifier les réponses
 * 402 et 403 attendues.
 */
@Component
public class AgencyStates {

    private final OrganizationRepository organizations;
    private final AgencySubscriptionRepository subscriptions;
    private final EntitlementService entitlements;
    private final OrganizationSettingsRepository settings;
    private final JdbcTemplate jdbc;
    private final AgencyPlan agencyPlan;

    public AgencyStates(
            OrganizationRepository organizations,
            AgencySubscriptionRepository subscriptions,
            EntitlementService entitlements,
            OrganizationSettingsRepository settings,
            JdbcTemplate jdbc,
            AgencyPlan agencyPlan) {
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.entitlements = entitlements;
        this.settings = settings;
        this.jdbc = jdbc;
        this.agencyPlan = agencyPlan;
    }

    /** Agence dont l'essai a pris fin il y a 8 jours : délai de grâce passé, lecture seule. */
    public void readOnly(String orgId) {
        agency(orgId);
        AgencySubscriptionEntity s =
                subscriptions.findByOrgId(orgId).orElseGet(AgencySubscriptionEntity::new);
        s.setOrgId(orgId);
        s.setStatus(SubscriptionStatus.TRIAL);
        s.setTrialEndsAt(LocalDateTime.now().minusDays(8));
        s.setPlan(null);
        s.setPaidUntil(null);
        subscriptions.saveAndFlush(s);
        agencyPlan.forget(orgId);
    }

    /**
     * Agence de nouveau en essai (14 jours) : fin de la lecture seule posée par {@link #readOnly}.
     */
    public void active(String orgId) {
        agency(orgId);
        AgencySubscriptionEntity s =
                subscriptions.findByOrgId(orgId).orElseGet(AgencySubscriptionEntity::new);
        s.setOrgId(orgId);
        s.setStatus(SubscriptionStatus.TRIAL);
        s.setTrialEndsAt(LocalDateTime.now().plusDays(14));
        s.setPlan(null);
        s.setPaidUntil(null);
        subscriptions.saveAndFlush(s);
        agencyPlan.forget(orgId);
    }

    /**
     * Agence sortie de l'essai, qui paie le niveau donné : essai fini depuis 10 jours, période
     * payée pour 20 jours encore. {@link #active} la remet en essai.
     */
    public void paying(String orgId, Plan plan) {
        agency(orgId);
        AgencySubscriptionEntity s =
                subscriptions.findByOrgId(orgId).orElseGet(AgencySubscriptionEntity::new);
        s.setOrgId(orgId);
        s.setStatus(SubscriptionStatus.ACTIVE);
        s.setPlan(plan);
        s.setBillingPeriod(BillingPeriod.MONTHLY);
        s.setTrialEndsAt(LocalDateTime.now().minusDays(10));
        s.setPaidUntil(LocalDateTime.now().plusDays(20));
        subscriptions.saveAndFlush(s);
        agencyPlan.forget(orgId);
    }

    /** Module de nouveau actif ({@link #moduleOff} défait). */
    public void moduleOn(String orgId, Feature feature) {
        entitlements.setEnabled(orgId, feature.key(), true);
    }

    /** Module coupé pour l'agence ({@code feature_flag}). */
    public void moduleOff(String orgId, Feature feature) {
        entitlements.setEnabled(orgId, feature.key(), false);
    }

    public void trialPassed(String orgId, String agent) {
        jdbc.update(
                "insert into agent_trial(org_id,agent_key,passed,tested_at) values(?,?,true,CURRENT_TIMESTAMP)",
                orgId,
                agent);
    }

    /** IA générative allumée, annexe acceptée ; fichiers et photos compris, tous les champs lus. */
    public void aiOn(String orgId) {
        ai(orgId, Map.of("files", true));
    }

    /**
     * IA allumée avec d'autres réglages ({@code generative}, {@code region}, {@code fieldsOff}).
     */
    public void ai(String orgId, Map<String, Object> changes) {
        OrganizationSettings row = settings.findByOrgId(orgId).orElseGet(OrganizationSettings::new);
        row.setOrgId(orgId);
        Map<String, Object> all =
                row.getSettings() == null ? new HashMap<>() : new HashMap<>(row.getSettings());
        Map<String, Object> section = new HashMap<>();
        section.put("generative", true);
        section.put(
                "annex",
                Map.of("version", "test", "acceptedAt", "2026-12-28T10:00", "acceptedBy", "test"));
        section.putAll(changes);
        all.put("ai", section);
        row.setSettings(all);
        settings.saveAndFlush(row);
    }

    /** Agence enregistrée (type agence), créée si besoin. */
    public void agency(String orgId) {
        if (organizations.findByOrgId(orgId).isPresent()) {
            return;
        }
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence " + orgId);
        organizations.saveAndFlush(o);
    }

    /** Efface une agence de test validée pour de vrai (tests de simultanéité). */
    public void erase(String orgId) {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        // Plusieurs passes : l'ordre des clés étrangères n'est pas connu d'avance.
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", orgId);
                } catch (DataAccessException fkStillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }
}
