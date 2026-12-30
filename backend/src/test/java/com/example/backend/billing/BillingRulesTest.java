package com.example.backend.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.backend.entitlement.Feature;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class BillingRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 9, 0);

    @Test
    void thePriceIsTheLevelPriceTimesTheUsers() {
        // Grille du 2026-12-29 : 119, 189, 249 et 299 MAD HT par utilisateur et par mois.
        assertThat(Plan.values())
                .containsExactly(Plan.ESSENTIEL, Plan.AGENCE, Plan.PREMIUM, Plan.RESEAU);
        assertThat(Plan.ESSENTIEL.seatMonthlyCents()).isEqualTo(11_900);
        assertThat(Plan.AGENCE.seatMonthlyCents()).isEqualTo(18_900);
        assertThat(Plan.PREMIUM.seatMonthlyCents()).isEqualTo(24_900);
        assertThat(Plan.RESEAU.seatMonthlyCents()).isEqualTo(29_900);

        Pricing.Quote m = Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, 5);
        assertThat(m.seats()).isEqualTo(5);
        assertThat(m.lines()).hasSize(1);
        assertThat(m.lines().get(0).quantity()).isEqualTo(5);
        assertThat(m.lines().get(0).unitCents()).isEqualTo(18_900);
        assertThat(m.htCents()).isEqualTo(94_500); // 5 × 189
        assertThat(m.tvaCents()).isEqualTo(18_900);
        assertThat(m.ttcCents()).isEqualTo(113_400);

        // Annuel : 95, 151, 199 et 239 MAD par utilisateur et par mois, tels que décidés.
        Pricing.Quote a = Pricing.quote(Plan.ESSENTIEL, BillingPeriod.ANNUAL, 1);
        assertThat(a.htCents()).isEqualTo(114_000); // 95 × 12
        assertThat(a.monthlyHtCents()).isEqualTo(9_500);
        assertThat(Pricing.quote(Plan.AGENCE, BillingPeriod.ANNUAL, 1).monthlyHtCents())
                .isEqualTo(15_100);
        assertThat(Pricing.quote(Plan.PREMIUM, BillingPeriod.ANNUAL, 1).monthlyHtCents())
                .isEqualTo(19_900);
        assertThat(Pricing.quote(Plan.RESEAU, BillingPeriod.ANNUAL, 1).monthlyHtCents())
                .isEqualTo(23_900);

        // Un niveau n'est lié à aucun nombre d'agents : un agent seul peut prendre Réseau.
        assertThat(Pricing.quote(Plan.RESEAU, BillingPeriod.MONTHLY, 1).htCents())
                .isEqualTo(29_900);
        assertThat(Pricing.quote(Plan.ESSENTIEL, BillingPeriod.MONTHLY, 20).htCents())
                .isEqualTo(238_000);

        assertThatThrownBy(() -> Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(
                        () -> Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, Plan.MAX_SEATS + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theFounderPriceHalvesThePeriodAndItsVat() {
        Pricing.Quote m = Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, 5, true);
        assertThat(m.founder()).isTrue();
        assertThat(m.lines()).hasSize(2);
        Pricing.Line discount = m.lines().get(1);
        assertThat(discount.label()).startsWith("Prix fondateur −50 %");
        assertThat(discount.totalCents()).isEqualTo(-47_250);
        assertThat(m.htCents()).isEqualTo(47_250);
        assertThat(m.tvaCents()).isEqualTo(9_450);
        assertThat(m.ttcCents()).isEqualTo(56_700);

        Pricing.Quote a = Pricing.quote(Plan.ESSENTIEL, BillingPeriod.ANNUAL, 1, true);
        assertThat(a.htCents()).isEqualTo(57_000); // 95 × 12 ÷ 2
        assertThat(a.monthlyHtCents()).isEqualTo(4_750);

        assertThat(Pricing.quote(Plan.RESEAU, BillingPeriod.MONTHLY, 1).founder()).isFalse();
        assertThat(Plan.FOUNDER_MAX_AGENCIES).isEqualTo(20);
    }

    @Test
    void eachLevelIncludesTheOnesBelow() {
        assertThat(Plan.RESEAU.includes(Plan.PREMIUM)).isTrue();
        assertThat(Plan.PREMIUM.includes(Plan.AGENCE)).isTrue();
        assertThat(Plan.AGENCE.includes(Plan.PREMIUM)).isFalse();
        assertThat(Plan.ESSENTIEL.includes(null)).isTrue();
    }

    @Test
    void theQuotasFollowTheGridPerUser() {
        assertThat(PlanLimits.of(Plan.ESSENTIEL).messages(3)).isEqualTo(150); // 50 × 3
        assertThat(PlanLimits.of(Plan.AGENCE).messages(3)).isEqualTo(300);
        assertThat(PlanLimits.of(Plan.PREMIUM).messages(2)).isEqualTo(300);
        assertThat(PlanLimits.of(Plan.RESEAU).messages(1)).isEqualTo(200);
        assertThat(PlanLimits.of(Plan.ESSENTIEL).aiRequests(2)).isEqualTo(200);
        assertThat(PlanLimits.of(Plan.RESEAU).aiRequests(2)).isEqualTo(6_000);
        // L'IA avancée et la lecture des photos selon le niveau.
        assertThat(PlanLimits.of(Plan.AGENCE).advancedAi()).isFalse();
        assertThat(PlanLimits.of(Plan.PREMIUM).advancedAiRequests(4)).isEqualTo(400);
        assertThat(PlanLimits.of(Plan.RESEAU).deeperAiThinking()).isTrue();
        assertThat(PlanLimits.of(Plan.ESSENTIEL).aiReadsFiles()).isFalse();
        assertThat(PlanLimits.of(Plan.AGENCE).aiReadsFiles()).isTrue();
        assertThat(PlanLimits.of(Plan.ESSENTIEL).apiRequestsPerMinute()).isZero();
        assertThat(PlanLimits.of(Plan.AGENCE).apiRequestsPerMinute()).isEqualTo(60);
        assertThat(PlanLimits.of(Plan.PREMIUM).apiRequestsPerMinute()).isEqualTo(600);
        // Un quota par siège compte au moins un utilisateur.
        assertThat(PlanLimits.of(Plan.ESSENTIEL).messages(0)).isEqualTo(50);
    }

    @Test
    void modulesAreSplitByLevel() {
        Feature journey = Feature.MODULE_JOURNEY;
        assertThat(PlanFeatures.includes(Plan.AGENCE, journey)).isFalse();
        assertThat(PlanFeatures.includes(Plan.PREMIUM, journey)).isTrue();
        assertThat(PlanFeatures.includes(Plan.ESSENTIEL, Feature.MODULE_WIN_LOSS)).isFalse();
        assertThat(PlanFeatures.includes(Plan.AGENCE, Feature.MODULE_WIN_LOSS)).isTrue();
        assertThat(PlanFeatures.includes(Plan.PREMIUM, Feature.MODULE_MEETING)).isFalse();
        assertThat(PlanFeatures.includes(Plan.RESEAU, Feature.MODULE_MEETING)).isTrue();
        // Dans tous les niveaux : bourse aux mandats, assistant IA, signature, export.
        for (Feature f :
                java.util.List.of(
                        Feature.MODULE_MANDATE_MARKETPLACE,
                        Feature.MODULE_ASSISTANT,
                        Feature.ADDON_ESIGN,
                        Feature.ADDON_EXPORT)) {
            assertThat(PlanFeatures.includes(Plan.ESSENTIEL, f)).as(f.key()).isTrue();
        }
    }

    @Test
    void theFounderPriceCoversPeriodsStartingBeforeItsEnd() {
        AgencySubscriptionEntity s = new AgencySubscriptionEntity();
        assertThat(SubscriptionService.founderAt(s, NOW)).isFalse();
        s.setFounderUntil(NOW.plusMonths(12));
        assertThat(SubscriptionService.founderAt(s, NOW)).isTrue();
        assertThat(SubscriptionService.founderAt(s, NOW.plusMonths(11))).isTrue();
        assertThat(SubscriptionService.founderAt(s, NOW.plusMonths(12))).isFalse();
        assertThat(SubscriptionService.founderMonthsLeft(s, NOW)).isEqualTo(12);
        assertThat(SubscriptionService.founderMonthsLeft(s, NOW.plusMonths(7).plusDays(3)))
                .isEqualTo(5);
        assertThat(SubscriptionService.founderMonthsLeft(s, NOW.plusMonths(12))).isZero();
    }

    @Test
    void accessGoesFromTrialToGraceToReadOnly() {
        LocalDateTime trialEnd = NOW.plusDays(2);
        assertThat(state(SubscriptionStatus.TRIAL, trialEnd, null, NOW))
                .isEqualTo(SubscriptionAccess.State.TRIAL);
        assertThat(state(SubscriptionStatus.TRIAL, trialEnd, null, NOW.plusDays(5)))
                .isEqualTo(SubscriptionAccess.State.PAYMENT_DUE);
        SubscriptionAccess late =
                SubscriptionAccess.of(SubscriptionStatus.TRIAL, trialEnd, null, NOW.plusDays(9), 7);
        assertThat(late.state()).isEqualTo(SubscriptionAccess.State.READ_ONLY);
        assertThat(late.readOnlyFrom()).isEqualTo(trialEnd.plusDays(7));
        assertThat(late.canWrite()).isFalse();
    }

    @Test
    void aPaidPeriodCoversBeyondTheTrialAndCancellationHasNoGrace() {
        LocalDateTime paid = NOW.plusMonths(1);
        assertThat(state(SubscriptionStatus.ACTIVE, NOW.minusDays(20), paid, NOW))
                .isEqualTo(SubscriptionAccess.State.ACTIVE);
        assertThat(state(SubscriptionStatus.ACTIVE, NOW.minusDays(20), paid, paid.plusDays(1)))
                .isEqualTo(SubscriptionAccess.State.PAYMENT_DUE);
        assertThat(state(SubscriptionStatus.CANCELLED, NOW.minusDays(20), paid, NOW))
                .isEqualTo(SubscriptionAccess.State.ACTIVE);
        assertThat(state(SubscriptionStatus.CANCELLED, NOW.minusDays(20), paid, paid.plusDays(1)))
                .isEqualTo(SubscriptionAccess.State.READ_ONLY);
        assertThat(state(SubscriptionStatus.COMPLIMENTARY, NOW.minusYears(1), null, NOW))
                .isEqualTo(SubscriptionAccess.State.COMPLIMENTARY);
    }

    @Test
    void onlyWritesOutsideBillingThePortalAndWebhooksAreGuarded() {
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/dossiers")).isTrue();
        assertThat(SubscriptionGuard.applies("DELETE", "/api/v1/annonces/3")).isTrue();
        assertThat(SubscriptionGuard.applies("GET", "/api/v1/dossiers")).isFalse();
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/billing/subscription")).isFalse();
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/portal/leads")).isFalse();
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/webhooks/stripe")).isFalse();
        assertThat(SubscriptionGuard.applies("PUT", "/api/v1/me")).isFalse();
        assertThat(SubscriptionGuard.applies("PUT", "/api/v1/me/photo")).isFalse();
        // Même début que « /api/v1/me », mais ce sont des écritures de l'agence.
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/meetings")).isTrue();
        assertThat(SubscriptionGuard.applies("POST", "/api/v1/messages")).isTrue();
    }

    @Test
    void stripeSignaturesAreCheckedInConstantTimeAndExpire() {
        String body = "{\"type\":\"invoice.paid\"}";
        long t = 1_800_000_000L;
        String header = "t=" + t + ",v1=" + StripeSignature.hmac("whsec_x", t + "." + body);
        assertThat(StripeSignature.valid(body, header, "whsec_x", t + 10)).isTrue();
        assertThat(StripeSignature.valid(body, header, "whsec_y", t + 10)).isFalse();
        assertThat(StripeSignature.valid(body + " ", header, "whsec_x", t + 10)).isFalse();
        assertThat(StripeSignature.valid(body, header, "whsec_x", t + 301)).isFalse();
        assertThat(StripeSignature.valid(body, "v1=abc", "whsec_x", t)).isFalse();
        assertThat(StripeSignature.valid(body, null, "whsec_x", t)).isFalse();
    }

    @Test
    void amountsAreWrittenInFrenchWords() {
        assertThat(InvoiceService.inWords(154_800))
                .isEqualTo("mille cinq cent quarante-huit dirhams");
        assertThat(InvoiceService.inWords(79_488))
                .isEqualTo("sept cent quatre-vingt-quatorze dirhams et quatre-vingt-huit centimes");
        assertThat(InvoiceService.money(154_800)).isEqualTo("1\u00a0548,00\u00a0MAD");
    }

    @Test
    void noticesAreKeyedSoEachIsSentOnce() {
        AgencySubscriptionEntity s = new AgencySubscriptionEntity();
        LocalDateTime end = NOW.plusDays(2);
        SubscriptionAccess trial =
                SubscriptionAccess.of(SubscriptionStatus.TRIAL, end, null, NOW, 7);
        assertThat(SubscriptionService.notice(s, trial, NOW))
                .isEqualTo("TRIAL_ENDING:" + end.toLocalDate());
        s.setPlan(Plan.AGENCE);
        assertThat(SubscriptionService.notice(s, trial, NOW)).isNull();
        SubscriptionAccess due =
                SubscriptionAccess.of(SubscriptionStatus.TRIAL, end, null, NOW.plusDays(4), 7);
        assertThat(SubscriptionService.notice(s, due, NOW.plusDays(4))).startsWith("PAYMENT_DUE:");
    }

    private static SubscriptionAccess.State state(
            SubscriptionStatus status,
            LocalDateTime trialEnd,
            LocalDateTime paid,
            LocalDateTime now) {
        return SubscriptionAccess.of(status, trialEnd, paid, now, 7).state();
    }
}
