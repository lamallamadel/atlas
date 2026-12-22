package com.example.backend.publicapi;

import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.Plan;
import com.example.backend.entity.ApiKeyEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Limite de débit d'une clé d'API publique (SF-20, EX-API-014, D-API-03) : 60 requêtes par minute,
 * 600 pour le palier Réseau. L'administrateur peut la baisser pour une clé, jamais la dépasser.
 */
@Component
public class ApiKeyLimits {

    public static final int STANDARD = 60;
    public static final int NETWORK = 600;

    private final AgencySubscriptionRepository subscriptions;

    public ApiKeyLimits(AgencySubscriptionRepository subscriptions) {
        this.subscriptions = subscriptions;
    }

    /** Plus haute limite qu'une clé de cette agence peut avoir. */
    @Transactional(readOnly = true)
    public int ceiling(String orgId) {
        return subscriptions
                        .findByOrgId(orgId)
                        .map(s -> s.getPlan() == Plan.RESEAU)
                        .orElse(false)
                ? NETWORK
                : STANDARD;
    }

    /**
     * Limite demandée pour une clé : vide = le plafond de l'agence ; hors de 1 … plafond, refusée.
     */
    public int choose(String orgId, Integer requested) {
        int max = ceiling(orgId);
        if (requested == null) {
            return max;
        }
        if (requested < 1 || requested > max) {
            throw new IllegalArgumentException(
                    "API_LIMIT_INVALID: entre 1 et " + max + " requêtes par minute pour une clé.");
        }
        return requested;
    }

    /**
     * Limite appliquée à une clé : la sienne, ou pour une clé d'avant SF-20 celle de son ancien
     * niveau (FREE 60, PRO 600, ENTERPRISE 6000), pour ne rien casser chez qui s'en sert.
     */
    public static int effective(ApiKeyEntity key) {
        if (key.getRequestsPerMinute() != null) {
            return key.getRequestsPerMinute();
        }
        ApiKeyEntity.ApiTier tier =
                key.getTier() == null ? ApiKeyEntity.ApiTier.FREE : key.getTier();
        return switch (tier) {
            case FREE -> 60;
            case PRO -> 600;
            case ENTERPRISE -> 6000;
        };
    }
}
