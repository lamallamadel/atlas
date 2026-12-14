package com.example.backend.adoption;

import com.example.backend.account.UserProfileRepository;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.entity.TenantOnboardingEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.TenantOnboardingRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Liste de démarrage de l'essai : quatre étapes lues dans les données de l'agence (rien à cocher à
 * la main), pour qu'une agence en essai voie ce qui lui reste à faire avant de décider.
 *
 * <ul>
 *   <li>{@code leads} : au moins un dossier (créé ou importé) ;
 *   <li>{@code whatsapp} : un numéro WhatsApp Business configuré et actif ;
 *   <li>{@code team} : un collègue invité, ou au moins deux membres connus ;
 *   <li>{@code listings} : au moins une annonce publiée.
 * </ul>
 */
@Service
public class TrialChecklistService {

    public static final List<String> STEP_KEYS = List.of("leads", "whatsapp", "team", "listings");

    public record Step(String key, boolean done) {}

    public record Checklist(
            String subscriptionState,
            LocalDateTime trialEndsAt,
            List<Step> steps,
            int doneCount,
            int totalCount) {}

    private final DossierRepository dossiers;
    private final AnnonceRepository annonces;
    private final WhatsAppProviderConfigRepository whatsApp;
    private final TenantOnboardingRepository onboarding;
    private final UserProfileRepository profiles;
    private final SubscriptionService subscriptions;

    public TrialChecklistService(
            DossierRepository dossiers,
            AnnonceRepository annonces,
            WhatsAppProviderConfigRepository whatsApp,
            TenantOnboardingRepository onboarding,
            UserProfileRepository profiles,
            SubscriptionService subscriptions) {
        this.dossiers = dossiers;
        this.annonces = annonces;
        this.whatsApp = whatsApp;
        this.onboarding = onboarding;
        this.profiles = profiles;
        this.subscriptions = subscriptions;
    }

    @Transactional(readOnly = true)
    public Checklist checklist(String orgId) {
        List<Step> steps =
                List.of(
                        new Step("leads", dossiers.countByOrgId(orgId) > 0),
                        new Step(
                                "whatsapp",
                                whatsApp.findByOrgId(orgId)
                                        .map(c -> Boolean.TRUE.equals(c.getEnabled()))
                                        .orElse(false)),
                        new Step(
                                "team",
                                onboarding.existsByOrgIdAndTeamMemberInvitedTrue(orgId)
                                        || profiles.findByOrgId(orgId).size() >= 2),
                        new Step("listings", publishedListings(orgId) > 0));
        int done = (int) steps.stream().filter(Step::done).count();
        SubscriptionService.StatusView status = subscriptions.status(orgId);
        String state = status.state() == null ? null : status.state().name();
        LocalDateTime trialEnd = "TRIAL".equals(state) ? status.coveredUntil() : null;
        return new Checklist(state, trialEnd, steps, done, steps.size());
    }

    /** Retient qu'un membre a invité un collègue (étape « team »). */
    @Transactional
    public void recordInvite(String orgId, String userId) {
        if (orgId == null || userId == null) {
            return;
        }
        TenantOnboardingEntity row =
                onboarding
                        .findByOrgIdAndUserId(orgId, userId)
                        .orElseGet(
                                () -> {
                                    TenantOnboardingEntity created = new TenantOnboardingEntity();
                                    created.setOrgId(orgId);
                                    created.setUserId(userId);
                                    created.setCompletedSteps(new HashMap<>());
                                    created.setDismissedTooltips(new HashMap<>());
                                    created.setWatchedTutorials(new HashMap<>());
                                    created.setCurrentStep("welcome");
                                    return created;
                                });
        row.setTeamMemberInvited(true);
        onboarding.save(row);
    }

    private long publishedListings(String orgId) {
        Long published = annonces.countByOrgIdAndStatus(orgId, AnnonceStatus.PUBLISHED);
        Long legacy = annonces.countByOrgIdAndStatus(orgId, AnnonceStatus.ACTIVE);
        return (published == null ? 0 : published) + (legacy == null ? 0 : legacy);
    }
}
