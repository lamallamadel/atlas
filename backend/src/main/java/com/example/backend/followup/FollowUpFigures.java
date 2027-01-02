package com.example.backend.followup;

import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chiffres de la carte « Suivi des leads » de l'écran Agents IA (SF-33 § 6) : plans proposés sur 7
 * jours glissants, et plans qui attendent une validation. Les plans validés et les plans arrêtés
 * par une réponse se comptent avec la validation et les arrêts (lots 5.2 et 5.3).
 */
@Service
public class FollowUpFigures {

    public static final int FIGURE_DAYS = 7;

    private final FollowUpPlanRepository plans;

    public FollowUpFigures(FollowUpPlanRepository plans) {
        this.plans = plans;
    }

    @Transactional(readOnly = true)
    public long proposedThisWeek(String orgId) {
        return plans.countByOrgIdAndCreatedAtGreaterThanEqual(
                orgId, LocalDateTime.now().minusDays(FIGURE_DAYS));
    }

    /** Plans proposés que personne n'a encore validés ni écartés : ce qu'il reste à traiter. */
    @Transactional(readOnly = true)
    public long validated(String org) {
        return plans.countByOrgIdAndValidatedAtGreaterThanEqual(
                org, LocalDateTime.now().minusDays(FIGURE_DAYS));
    }

    public long replies(String org) {
        return plans.countByOrgIdAndStopReasonAndStoppedAtGreaterThanEqual(
                org, "REPLY", LocalDateTime.now().minusDays(FIGURE_DAYS));
    }

    public long toValidate(String orgId) {
        return plans.countByOrgIdAndStatus(orgId, FollowUpPlan.PROPOSED);
    }
}
