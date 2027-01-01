package com.example.backend.dossiermandate;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.dossiermandate.DossierMandateTermsService.Conditions;
import com.example.backend.dossiermandate.DossierMandateTermsService.Pricing;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.learning.PriceGapCalculator;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Calculs de la carte « Prix et conditions » (SF-03 EX-CRM-071 à 073), sans base. */
class DossierMandatePricingTest {

    private static Pricing pricing(String low, String high, String price, Double gap) {
        return DossierMandateTermsService.pricing(
                low == null ? null : new BigDecimal(low),
                high == null ? null : new BigDecimal(high),
                low == null ? null : DossierMandateTermsService.ESTIMATE_DOSSIER,
                price == null ? null : new BigDecimal(price),
                gap,
                null,
                null);
    }

    @Test
    void aPriceInsideTheRange_isWithin_andHasNoGap() {
        Pricing p = pricing("2300000", "2500000", "2450000", null);

        assertThat(p.position()).isEqualTo(DossierMandateTermsService.WITHIN);
        assertThat(p.priceOnHighPercent()).isEqualByComparingTo("98.0");
        assertThat(p.gapPercent()).isNull();
    }

    @Test
    void theBoundsBelongToTheRange() {
        assertThat(pricing("2300000", "2500000", "2300000", null).position())
                .isEqualTo(DossierMandateTermsService.WITHIN);
        assertThat(pricing("2300000", "2500000", "2500000", null).position())
                .isEqualTo(DossierMandateTermsService.WITHIN);
    }

    @Test
    void aPriceAboveTheHighEstimate_saysByHowMuch() {
        // 2 700 000 / 2 500 000 = 108 % ; 200 000 / 2 500 000 = 8 %.
        Pricing p = pricing("2300000", "2500000", "2700000", null);

        assertThat(p.position()).isEqualTo(DossierMandateTermsService.ABOVE);
        assertThat(p.priceOnHighPercent()).isEqualByComparingTo("108.0");
        assertThat(p.gapPercent()).isEqualByComparingTo("8.0");
    }

    @Test
    void aPriceBelowTheLowEstimate_saysByHowMuch() {
        // 2 185 000 sous 2 300 000 : 115 000 / 2 300 000 = 5 %.
        Pricing p = pricing("2300000", "2500000", "2185000", null);

        assertThat(p.position()).isEqualTo(DossierMandateTermsService.BELOW);
        assertThat(p.priceOnHighPercent()).isEqualByComparingTo("87.4");
        assertThat(p.gapPercent()).isEqualByComparingTo("5.0");
    }

    @Test
    void withoutPriceOrWithoutEstimate_nothingIsCompared() {
        Pricing noPrice = pricing("2300000", "2500000", null, null);
        assertThat(noPrice.position()).isNull();
        assertThat(noPrice.priceOnHighPercent()).isNull();
        assertThat(noPrice.estimateHigh()).isEqualByComparingTo("2500000");

        Pricing noEstimate = pricing(null, null, "2450000", 0.2);
        assertThat(noEstimate.position()).isNull();
        assertThat(noEstimate.estimateSource()).isNull();
        // Le repère du marché ne dépend pas de l'estimation.
        assertThat(noEstimate.marketGap()).isEqualTo(0.2);
    }

    @Test
    void theMarketGap_usesTheRoundingAndTheThresholdOfTheSuggestion() {
        assertThat(pricing(null, null, "1", 0.21349).marketGap()).isEqualTo(0.213);
        assertThat(pricing(null, null, "1", 0.21349).marketWellAbove()).isTrue();
        // Le seuil lui-même n'est pas « nettement au-dessus » : la suggestion ne se lève pas.
        assertThat(pricing(null, null, "1", PriceGapCalculator.WELL_ABOVE).marketWellAbove())
                .isFalse();
        assertThat(pricing(null, null, "1", -0.08).marketGap()).isEqualTo(-0.08);
        assertThat(pricing(null, null, "1", null).marketGap()).isNull();
        assertThat(pricing(null, null, "1", null).marketWellAbove()).isFalse();
    }

    @Test
    void rentalConditions_comeFromTheListing_withTheDepositInDirhams() {
        Annonce a = new Annonce();
        a.setType(AnnonceType.RENT);
        a.setStatus(AnnonceStatus.PUBLISHED);
        a.setPrice(new BigDecimal("8500"));
        Map<String, Object> rules = new HashMap<>();
        rules.put("monthlyCharges", 450);
        rules.put("chargesIncluded", false);
        rules.put("depositMonths", 2);
        rules.put("minLeaseMonths", 12);
        rules.put("availableFrom", "2027-02-01");
        rules.put("petsAllowed", true);
        a.setRulesJson(rules);

        Conditions c = DossierMandateTermsService.conditions(a);

        assertThat(c.editable()).isTrue();
        assertThat(c.monthlyCharges()).isEqualByComparingTo("450");
        assertThat(c.chargesIncluded()).isFalse();
        assertThat(c.depositMonths()).isEqualTo(2);
        assertThat(c.depositAmount()).isEqualByComparingTo("17000");
        assertThat(c.minLeaseMonths()).isEqualTo(12);
        assertThat(c.availableFrom()).isEqualTo("2027-02-01");
    }

    @Test
    void withoutARentalListing_conditionsAreEmptyAndNotEditable() {
        assertThat(DossierMandateTermsService.conditions(null).editable()).isFalse();

        Annonce sale = new Annonce();
        sale.setType(AnnonceType.SALE);
        sale.setStatus(AnnonceStatus.PUBLISHED);
        sale.setRulesJson(Map.of("depositMonths", 2));
        Conditions c = DossierMandateTermsService.conditions(sale);
        assertThat(c.editable()).isFalse();
        assertThat(c.depositMonths()).isNull();

        Annonce archived = new Annonce();
        archived.setType(AnnonceType.RENT);
        archived.setStatus(AnnonceStatus.ARCHIVED);
        archived.setRulesJson(Map.of("depositMonths", 0));
        Conditions old = DossierMandateTermsService.conditions(archived);
        assertThat(old.editable()).isFalse();
        assertThat(old.depositMonths()).isZero();
        assertThat(old.depositAmount()).isNull();
    }
}
