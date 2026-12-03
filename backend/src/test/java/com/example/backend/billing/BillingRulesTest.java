package com.example.backend.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class BillingRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 9, 0);

    @Test
    void pricesFollowTheOfferWithAnnualDiscountAndVat() {
        Pricing.Quote m = Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, 2);
        assertThat(m.htCents()).isEqualTo(129_000 + 2 * 9_900);
        assertThat(m.tvaCents()).isEqualTo(Math.round((129_000 + 19_800) * 0.2));
        assertThat(m.ttcCents()).isEqualTo(m.htCents() + m.tvaCents());
        assertThat(m.lines()).hasSize(2);

        Pricing.Quote a = Pricing.quote(Plan.ESSENTIEL, BillingPeriod.ANNUAL, 0);
        assertThat(a.htCents()).isEqualTo(662_400); // 690 × 12 × 0,8
        assertThat(a.monthlyHtCents()).isEqualTo(55_200); // 552 MAD par mois
        assertThat(Pricing.quote(Plan.RESEAU, BillingPeriod.MONTHLY, 0).htCents())
                .isEqualTo(249_000);

        assertThatThrownBy(() -> Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Pricing.quote(Plan.AGENCE, BillingPeriod.MONTHLY, 51))
                .isInstanceOf(IllegalArgumentException.class);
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
