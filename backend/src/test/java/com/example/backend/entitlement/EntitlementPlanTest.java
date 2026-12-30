package com.example.backend.entitlement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.Plan;
import com.example.backend.repository.FeatureFlagRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Fonctions par niveau (grille du 2026-12-29) : un module allumé reste coupé hors du niveau de
 * l'agence, avec un message qui dit à partir de quel niveau il est inclus.
 */
class EntitlementPlanTest {

    private static final String ORG = "org-plan";

    private EntitlementService service(Plan plan) {
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        AgencyPlan plans = mock(AgencyPlan.class);
        when(plans.of(ORG)).thenReturn(new AgencyPlan.Effective(plan, 3, true, plan));
        return new EntitlementService(repo, "", plans);
    }

    @Test
    void essentielHasTheBaseButNotTheTeamModules() {
        EntitlementService s = service(Plan.ESSENTIEL);
        assertThat(s.isEnabled(ORG, Feature.MODULE_MANDATE_MARKETPLACE)).isTrue();
        assertThat(s.isEnabled(ORG, Feature.MODULE_ASSISTANT)).isTrue();
        assertThat(s.isEnabled(ORG, Feature.MODULE_WIN_LOSS)).isFalse();
        assertThat(s.isEnabled(ORG, Feature.ADDON_PUBLIC_API)).isFalse();
        assertThatThrownBy(() -> s.require(ORG, Feature.MODULE_WIN_LOSS))
                .isInstanceOf(FeatureDisabledException.class)
                .hasMessageContaining("PLAN_UPGRADE_REQUIRED")
                .hasMessageContaining("à partir du niveau Agence");
    }

    @Test
    void premiumAddsJourneyAndNewBuildsButNotMeetings() {
        EntitlementService s = service(Plan.PREMIUM);
        assertThat(s.isEnabled(ORG, Feature.MODULE_JOURNEY)).isTrue();
        assertThat(s.isEnabled(ORG, Feature.MODULE_NEUF)).isTrue();
        assertThat(s.isEnabled(ORG, Feature.MODULE_MEETING)).isFalse();
        assertThat(service(Plan.RESEAU).isEnabled(ORG, Feature.MODULE_MEETING)).isTrue();
    }

    @Test
    void theListSaysFromWhichLevelAModuleIsIncluded() {
        assertThat(service(Plan.AGENCE).list(ORG))
                .filteredOn(f -> f.key().equals("module.journey"))
                .singleElement()
                .satisfies(
                        f -> {
                            assertThat(f.enabled()).isFalse();
                            assertThat(f.includedInPlan()).isFalse();
                            assertThat(f.minimumPlan()).isEqualTo(Plan.PREMIUM);
                        });
    }
}
