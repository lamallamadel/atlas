package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BrandColorsTest {

    @Test
    void writesTheColourInLowercaseWithItsHash() {
        assertThat(BrandColors.normalize(" #0D2C4A ", "La couleur")).isEqualTo("#0d2c4a");
        assertThat(BrandColors.normalize("b55126", "La couleur")).isEqualTo("#b55126");
        assertThat(BrandColors.normalize("  ", "La couleur")).isNull();
        assertThat(BrandColors.normalize(null, "La couleur")).isNull();
    }

    @Test
    void refusesBadlyWrittenColours() {
        assertThatThrownBy(() -> BrandColors.normalize("#12345", "La couleur"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("six chiffres");
        assertThatThrownBy(() -> BrandColors.normalize("bleu", "La couleur"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesColoursTooLightUnderWhiteText() {
        // Atlas : marine 14,2:1, cuivre 5:1 ; jaune et gris clair sous 4,5:1.
        assertThat(BrandColors.contrastWithWhite("#0d2c4a")).isGreaterThan(14);
        assertThat(BrandColors.contrastWithWhite("#b55126")).isBetween(4.5, 5.1);
        assertThat(BrandColors.contrastWithWhite("#ffffff")).isEqualTo(1.0);
        assertThatThrownBy(() -> BrandColors.normalize("#ffd54f", "La couleur d'accent"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("trop claire");
        assertThatThrownBy(() -> BrandColors.normalize("#999999", "La couleur"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
