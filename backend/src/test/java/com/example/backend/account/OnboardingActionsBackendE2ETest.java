package com.example.backend.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.support.AgencyStates;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : progression de la mise en route ({@code /api/v1/onboarding}), propre à chaque
 * utilisateur dans son agence. Étapes connues seulement. Pas de module.
 */
@BackendE2ETest
class OnboardingActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-ONBOARD-A";
    private static final String B = "ORG-ONBOARD-B";

    @Autowired private AgencyStates agencies;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, "AGENT"));
    }

    @Test
    void eachUserCompletesItsOwnSteps() throws Exception {
        mockMvc.perform(as(post("/api/v1/onboarding/step/profile/complete"), A, "nadia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileCompleted").value(true));
        mockMvc.perform(as(post("/api/v1/onboarding/step/profile/complete"), A, "nadia"))
                .andExpect(status().isOk());

        mockMvc.perform(as(get("/api/v1/onboarding/progress"), A, "nadia"))
                .andExpect(jsonPath("$.profileCompleted").value(true))
                .andExpect(jsonPath("$.completedSteps.profile").exists());
        mockMvc.perform(as(get("/api/v1/onboarding/progress"), A, "karim"))
                .andExpect(jsonPath("$.profileCompleted").value(false));
        mockMvc.perform(as(get("/api/v1/onboarding/progress"), B, "nadia"))
                .andExpect(jsonPath("$.profileCompleted").value(false));
    }

    @Test
    void skippingEndsTheWizardForThatUserOnly() throws Exception {
        mockMvc.perform(as(post("/api/v1/onboarding/skip"), A, "nadia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.progressPercent").value(100))
                .andExpect(jsonPath("$.onboardingCompletedAt").exists());
        mockMvc.perform(as(get("/api/v1/onboarding/progress"), A, "karim"))
                .andExpect(jsonPath("$.progressPercent").value(0));
    }

    @Test
    void anUnknownStepIsRefused() throws Exception {
        mockMvc.perform(as(post("/api/v1/onboarding/step/n-importe-quoi/complete"), A, "nadia"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(get("/api/v1/onboarding/progress"), A, "nadia"))
                .andExpect(jsonPath("$.completedSteps['n-importe-quoi']").doesNotExist());
    }

    @Test
    void anOwnerHasNoAgencyWizardAndAReadOnlyAgencyKeepsItsProgress() throws Exception {
        mockMvc.perform(
                        post("/api/v1/onboarding/skip")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "proprio", "OWNER")))
                .andExpect(status().isForbidden());
        agencies.readOnly(A);
        mockMvc.perform(as(post("/api/v1/onboarding/skip"), A, "nadia"))
                .andExpect(status().isPaymentRequired());
    }
}
