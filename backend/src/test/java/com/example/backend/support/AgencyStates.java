package com.example.backend.support;

import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.SubscriptionStatus;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.OrganizationRepository;
import java.time.LocalDateTime;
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

    public AgencyStates(
            OrganizationRepository organizations,
            AgencySubscriptionRepository subscriptions,
            EntitlementService entitlements) {
        this.organizations = organizations;
        this.subscriptions = subscriptions;
        this.entitlements = entitlements;
    }

    /** Agence dont l'essai a pris fin il y a 8 jours : délai de grâce passé, lecture seule. */
    public void readOnly(String orgId) {
        agency(orgId);
        AgencySubscriptionEntity s =
                subscriptions.findByOrgId(orgId).orElseGet(AgencySubscriptionEntity::new);
        s.setOrgId(orgId);
        s.setStatus(SubscriptionStatus.TRIAL);
        s.setTrialEndsAt(LocalDateTime.now().minusDays(8));
        subscriptions.saveAndFlush(s);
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
        subscriptions.saveAndFlush(s);
    }

    /** Module de nouveau actif ({@link #moduleOff} défait). */
    public void moduleOn(String orgId, Feature feature) {
        entitlements.setEnabled(orgId, feature.key(), true);
    }

    /** Module coupé pour l'agence ({@code feature_flag}). */
    public void moduleOff(String orgId, Feature feature) {
        entitlements.setEnabled(orgId, feature.key(), false);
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
}
