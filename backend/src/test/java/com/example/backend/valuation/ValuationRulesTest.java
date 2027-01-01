package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.valuation.ValuationRules.Comparable;
import com.example.backend.valuation.ValuationRules.Correction;
import com.example.backend.valuation.ValuationRules.FloorBand;
import com.example.backend.valuation.ValuationRules.Reliability;
import com.example.backend.valuation.ValuationRules.Result;
import com.example.backend.valuation.ValuationRules.Scope;
import com.example.backend.valuation.ValuationRules.Subject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** SF-33, lot 4 : règles de l'estimation, version 1 (EX-AGT-081 à 084, R-AGT-18 et 19). */
class ValuationRulesTest {

    /** Cinq annonces de 100 m² à 10 000, 12 000, 14 000, 16 000 et 18 000 DH le m². */
    private static List<Comparable> five() {
        List<Comparable> out = new ArrayList<>();
        for (int perM2 = 10_000; perM2 <= 18_000; perM2 += 2_000) {
            out.add(new Comparable("Maârif", 100, perM2 * 100.0));
        }
        return out;
    }

    private static Subject sale(double surface, FloorBand band, String condition) {
        return new Subject(false, surface, band, condition);
    }

    @Test
    void theRangeIsMadeOfTheQuartilesOfThePricePerSquareMetre() {
        Result r =
                ValuationRules.estimate(
                        sale(100, FloorBand.LOW, "bon_etat"), Scope.DISTRICT, five());

        assertThat(r.comparables()).isEqualTo(5);
        assertThat(r.low()).isEqualTo(1_200_000L);
        assertThat(r.median()).isEqualTo(1_400_000L);
        assertThat(r.high()).isEqualTo(1_600_000L);
        assertThat(r.pricePerM2()).isEqualTo(14_000L);
        assertThat(r.reliability()).isEqualTo(Reliability.MEDIUM);
        assertThat(r.corrections())
                .containsExactly(
                        new Correction("SURFACE", 0, null, 100.0),
                        new Correction("FLOOR", 0, "LOW", null),
                        new Correction("CONDITION", 0, "bon_etat", null));
    }

    /** Surface +20 % : −5 % ; rez-de-chaussée : −3 % ; à rénover : −10 %. Ensemble : −18 %. */
    @Test
    void theThreeCorrectionsAddUpAndApplyToTheWholeRange() {
        Result r =
                ValuationRules.estimate(
                        sale(120, FloorBand.GROUND, "a_renover"), Scope.DISTRICT, five());

        assertThat(r.corrections())
                .extracting(Correction::percent)
                .containsExactly(-5.0, -3.0, -10.0);
        assertThat(r.low()).isEqualTo(1_180_000L);
        assertThat(r.median()).isEqualTo(1_380_000L);
        assertThat(r.high()).isEqualTo(1_570_000L);
        assertThat(r.pricePerM2()).isEqualTo(11_500L);
    }

    @Test
    void theSurfaceCorrectionIsAQuarterOfTheGapAndStopsAtFivePercent() {
        assertThat(ValuationRules.corrections(sale(110, null, null), 100).get(0).percent())
                .isEqualTo(-2.5);
        assertThat(ValuationRules.corrections(sale(90, null, null), 100).get(0).percent())
                .isEqualTo(2.5);
        assertThat(ValuationRules.corrections(sale(60, null, null), 100).get(0).percent())
                .isEqualTo(5.0);
        assertThat(ValuationRules.corrections(sale(300, null, null), 100).get(0).percent())
                .isEqualTo(-5.0);
    }

    @Test
    void aMissingFloorOrConditionCorrectsNothing() {
        List<Correction> c = ValuationRules.corrections(sale(100, null, null), 100);

        assertThat(c).extracting(Correction::code).containsExactly("SURFACE", "FLOOR", "CONDITION");
        assertThat(c).extracting(Correction::percent).containsExactly(0.0, 0.0, 0.0);
        assertThat(c.get(1).value()).isNull();
        assertThat(c.get(2).value()).isNull();
    }

    @Test
    void floorAndConditionHaveFixedPercentages() {
        assertThat(FloorBand.GROUND.percent()).isEqualTo(-3.0);
        assertThat(FloorBand.LOW.percent()).isZero();
        assertThat(FloorBand.HIGH_LIFT.percent()).isEqualTo(1.5);
        assertThat(FloorBand.HIGH_NO_LIFT.percent()).isEqualTo(-3.0);
        assertThat(ValuationRules.conditionPercent("neuf")).isEqualTo(5.0);
        assertThat(ValuationRules.conditionPercent("bon_etat")).isZero();
        assertThat(ValuationRules.conditionPercent("a_rafraichir")).isEqualTo(-3.0);
        assertThat(ValuationRules.conditionPercent("a_renover")).isEqualTo(-10.0);
    }

    /** CA-AGT-042 : sous trois comparables, ni fourchette, ni médiane, ni fiabilité. */
    @Test
    void underThreeComparablesThereIsNoFigureAtAll() {
        Result r =
                ValuationRules.estimate(
                        sale(100, FloorBand.LOW, "neuf"), Scope.DISTRICT, five().subList(0, 2));

        assertThat(r.comparables()).isEqualTo(2);
        assertThat(r.hasFigure()).isFalse();
        assertThat(r.low()).isNull();
        assertThat(r.median()).isNull();
        assertThat(r.high()).isNull();
        assertThat(r.pricePerM2()).isNull();
        assertThat(r.reliability()).isNull();
        assertThat(r.corrections()).isEmpty();
    }

    /**
     * R-AGT-19 : Bonne dès 8 dans le quartier, Moyenne de 3 à 7, Faible à l'échelle de la ville.
     */
    @Test
    void reliabilityOnlyDependsOnTheScopeAndTheNumberOfComparables() {
        assertThat(ValuationRules.reliability(Scope.DISTRICT, 2)).isNull();
        assertThat(ValuationRules.reliability(Scope.DISTRICT, 3)).isEqualTo(Reliability.MEDIUM);
        assertThat(ValuationRules.reliability(Scope.DISTRICT, 7)).isEqualTo(Reliability.MEDIUM);
        assertThat(ValuationRules.reliability(Scope.DISTRICT, 8)).isEqualTo(Reliability.GOOD);
        assertThat(ValuationRules.reliability(Scope.DISTRICT, 40)).isEqualTo(Reliability.GOOD);
        assertThat(ValuationRules.reliability(Scope.CITY, 2)).isNull();
        assertThat(ValuationRules.reliability(Scope.CITY, 3)).isEqualTo(Reliability.LOW);
        assertThat(ValuationRules.reliability(Scope.CITY, 40)).isEqualTo(Reliability.LOW);
    }

    /** Un loyer s'arrondit à la centaine, son prix au m² au dirham. */
    @Test
    void aRentIsRoundedToTheHundred() {
        List<Comparable> rents =
                List.of(
                        new Comparable("Maârif", 100, 8_000),
                        new Comparable("Maârif", 100, 9_000),
                        new Comparable("Maârif", 100, 10_000));

        Result r =
                ValuationRules.estimate(
                        new Subject(true, 100, FloorBand.HIGH_LIFT, null), Scope.DISTRICT, rents);

        assertThat(r.low()).isEqualTo(8_600L);
        assertThat(r.median()).isEqualTo(9_100L);
        assertThat(r.high()).isEqualTo(9_600L);
        assertThat(r.pricePerM2()).isEqualTo(91L);
    }

    /** R-AGT-02 : mêmes annonces, mêmes chiffres, quel que soit l'ordre de lecture. */
    @Test
    void theSameComparablesGiveTheSameFiguresInAnyOrder() {
        List<Comparable> shuffled = new ArrayList<>(five());
        Collections.reverse(shuffled);
        Collections.swap(shuffled, 0, 3);
        Subject subject = sale(87, FloorBand.HIGH_NO_LIFT, "a_rafraichir");

        Result a = ValuationRules.estimate(subject, Scope.DISTRICT, five());
        Result b = ValuationRules.estimate(subject, Scope.DISTRICT, shuffled);

        assertThat(b).isEqualTo(a);
        assertThat(a.low()).isLessThanOrEqualTo(a.median());
        assertThat(a.median()).isLessThanOrEqualTo(a.high());
    }
}
