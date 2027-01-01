package com.example.backend.dossierfinance;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.dossierfinance.DossierFinanceService.Financing;
import com.example.backend.dossierfinance.DossierFinanceService.Solvency;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Part de l'apport et taux d'effort (SF-03 EX-CRM-065 et 066) : un seul calcul, côté serveur. */
class DossierFinanceRatiosTest {

    private static DossierFinanceEntity financing(String down, String loan) {
        DossierFinanceEntity e = new DossierFinanceEntity("ORG", 1L);
        e.setDownPayment(down == null ? null : new BigDecimal(down));
        e.setLoanAmount(loan == null ? null : new BigDecimal(loan));
        return e;
    }

    private static DossierFinanceEntity income(String income) {
        DossierFinanceEntity e = new DossierFinanceEntity("ORG", 1L);
        e.setMonthlyNetIncome(income == null ? null : new BigDecimal(income));
        return e;
    }

    @Test
    void downPaymentShare_isRoundedToOneDecimal() {
        Financing f =
                DossierFinanceService.financing(
                        financing("400000", "1200000"), new BigDecimal("1800000"));

        assertThat(f.capacity()).isEqualByComparingTo("1600000");
        assertThat(f.downPaymentShare()).isEqualByComparingTo("22.2");
        assertThat(f.coversBudget()).isFalse();
        assertThat(f.shortfall()).isEqualByComparingTo("200000");
    }

    @Test
    void capacityEqualToTheBudget_coversIt() {
        Financing f =
                DossierFinanceService.financing(
                        financing("600000", "1200000"), new BigDecimal("1800000"));

        assertThat(f.coversBudget()).isTrue();
        assertThat(f.shortfall()).isNull();
        assertThat(f.downPaymentShare()).isEqualByComparingTo("33.3");
    }

    @Test
    void loanAlone_givesACapacityButNoShare() {
        Financing f =
                DossierFinanceService.financing(
                        financing(null, "900000"), new BigDecimal("1000000"));

        assertThat(f.capacity()).isEqualByComparingTo("900000");
        assertThat(f.downPaymentShare()).isNull();
        assertThat(f.shortfall()).isEqualByComparingTo("100000");
    }

    @Test
    void withoutBudget_nothingIsCompared() {
        for (BigDecimal budget : new BigDecimal[] {null, BigDecimal.ZERO}) {
            Financing f = DossierFinanceService.financing(financing("400000", "100000"), budget);

            assertThat(f.capacity()).isEqualByComparingTo("500000");
            assertThat(f.budget()).isNull();
            assertThat(f.downPaymentShare()).isNull();
            assertThat(f.coversBudget()).isNull();
            assertThat(f.shortfall()).isNull();
        }
    }

    @Test
    void nothingEntered_givesNoFigure() {
        Financing f = DossierFinanceService.financing(null, new BigDecimal("1800000"));

        assertThat(f.capacity()).isNull();
        assertThat(f.coversBudget()).isNull();
        assertThat(f.budget()).isEqualByComparingTo("1800000");
    }

    @Test
    void effortRate_isRentOverNetIncome() {
        Solvency s = DossierFinanceService.solvency(income("18000"), new BigDecimal("7000"), 33);

        assertThat(s.effortRate()).isEqualByComparingTo("38.9");
        assertThat(s.aboveThreshold()).isTrue();
        assertThat(s.thresholdPercent()).isEqualTo(33);
    }

    @Test
    void effortRateAtTheThreshold_isNotAbove() {
        Solvency s = DossierFinanceService.solvency(income("10000"), new BigDecimal("3300"), 33);

        assertThat(s.effortRate()).isEqualByComparingTo("33.0");
        assertThat(s.aboveThreshold()).isFalse();
    }

    @Test
    void thresholdOfTheAgency_movesTheAlert() {
        DossierFinanceEntity e = income("18000");

        assertThat(DossierFinanceService.solvency(e, new BigDecimal("7000"), 40).aboveThreshold())
                .isFalse();
        assertThat(DossierFinanceService.solvency(e, new BigDecimal("7000"), 38).aboveThreshold())
                .isTrue();
    }

    @Test
    void withoutRentOrIncome_noEffortRate() {
        assertThat(DossierFinanceService.solvency(income("18000"), null, 33).effortRate()).isNull();
        assertThat(DossierFinanceService.solvency(income("0"), new BigDecimal("7000"), 33))
                .satisfies(
                        s -> {
                            assertThat(s.effortRate()).isNull();
                            assertThat(s.aboveThreshold()).isNull();
                        });
        assertThat(
                        DossierFinanceService.solvency(income(null), new BigDecimal("7000"), 33)
                                .effortRate())
                .isNull();
    }

    @Test
    void percent_roundsHalfUp() {
        assertThat(DossierFinanceService.percent(new BigDecimal("1"), new BigDecimal("8")))
                .isEqualByComparingTo("12.5");
        assertThat(DossierFinanceService.percent(new BigDecimal("1005"), new BigDecimal("10000")))
                .isEqualByComparingTo("10.1");
    }
}
