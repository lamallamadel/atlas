package com.example.backend.closing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MontantEnLettresTest {

    @Test
    void unitsAndTens() {
        assertThat(MontantEnLettres.of(0)).isEqualTo("zéro");
        assertThat(MontantEnLettres.of(17)).isEqualTo("dix-sept");
        assertThat(MontantEnLettres.of(21)).isEqualTo("vingt et un");
        assertThat(MontantEnLettres.of(71)).isEqualTo("soixante et onze");
        assertThat(MontantEnLettres.of(75)).isEqualTo("soixante-quinze");
        assertThat(MontantEnLettres.of(80)).isEqualTo("quatre-vingts");
        assertThat(MontantEnLettres.of(81)).isEqualTo("quatre-vingt-un");
        assertThat(MontantEnLettres.of(91)).isEqualTo("quatre-vingt-onze");
        assertThat(MontantEnLettres.of(99)).isEqualTo("quatre-vingt-dix-neuf");
    }

    @Test
    void hundredsAgreeOnlyAtTheEnd() {
        assertThat(MontantEnLettres.of(100)).isEqualTo("cent");
        assertThat(MontantEnLettres.of(101)).isEqualTo("cent un");
        assertThat(MontantEnLettres.of(200)).isEqualTo("deux cents");
        assertThat(MontantEnLettres.of(250)).isEqualTo("deux cent cinquante");
        assertThat(MontantEnLettres.of(280)).isEqualTo("deux cent quatre-vingts");
    }

    @Test
    void thousandsAndMillions() {
        assertThat(MontantEnLettres.of(1000)).isEqualTo("mille");
        assertThat(MontantEnLettres.of(2000)).isEqualTo("deux mille");
        assertThat(MontantEnLettres.of(200_000)).isEqualTo("deux cent mille");
        assertThat(MontantEnLettres.of(80_000)).isEqualTo("quatre-vingt mille");
        assertThat(MontantEnLettres.of(1_000_000)).isEqualTo("un million");
        assertThat(MontantEnLettres.of(1_250_000))
                .isEqualTo("un million deux cent cinquante mille");
        assertThat(MontantEnLettres.of(2_400_000)).isEqualTo("deux millions quatre cent mille");
        assertThat(MontantEnLettres.of(125_000)).isEqualTo("cent vingt-cinq mille");
        assertThat(MontantEnLettres.of(3_000_000_000L)).isEqualTo("trois milliards");
    }
}
