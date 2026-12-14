package com.example.backend.messagequota;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.billing.Plan;
import org.junit.jupiter.api.Test;

class MessageQuotaRulesTest {

    @Test
    void eachPlanHasItsValidatedMonthlyQuota() {
        assertThat(MessageQuotaService.included(Plan.ESSENTIEL)).isEqualTo(300);
        assertThat(MessageQuotaService.included(Plan.AGENCE)).isEqualTo(800);
        assertThat(MessageQuotaService.included(Plan.RESEAU)).isEqualTo(2_000);
        // Essai : quota d'Essentiel.
        assertThat(MessageQuotaService.included(null)).isEqualTo(300);
        assertThat(MessageQuotaService.SMS_UNITS).isEqualTo(10);
        assertThat(MessageQuotaService.PACK_UNITS).isEqualTo(500);
        assertThat(MessageQuotaService.PACK_PRICE_HT_CENTS).isEqualTo(25_000);
    }

    @Test
    void alertsAt80AndThen100Percent() {
        assertThat(MessageQuotaService.alertLevel(0, 300)).isZero();
        assertThat(MessageQuotaService.alertLevel(239, 300)).isZero();
        assertThat(MessageQuotaService.alertLevel(240, 300)).isEqualTo(80);
        assertThat(MessageQuotaService.alertLevel(299, 300)).isEqualTo(80);
        assertThat(MessageQuotaService.alertLevel(300, 300)).isEqualTo(100);
        assertThat(MessageQuotaService.alertLevel(310, 300)).isEqualTo(100);
    }
}
