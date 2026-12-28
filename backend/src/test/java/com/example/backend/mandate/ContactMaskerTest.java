package com.example.backend.mandate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContactMaskerTest {

    @Test
    void masksPhonesEmailsAndMessagingLinks() {
        assertThat(ContactMasker.mask("Appelez le 06 61 00 03 33 ou le +212-661-000-333"))
                .isEqualTo("Appelez le " + ContactMasker.MASK + " ou le " + ContactMasker.MASK);
        assertThat(ContactMasker.mask("nadia.i@gmail.com ou nadia (at) gmail.com"))
                .doesNotContain("gmail");
        assertThat(ContactMasker.mask("wa.me/212661000333 et https://t.me/nadia"))
                .doesNotContain("wa.me")
                .doesNotContain("t.me");
    }

    @Test
    void findsAContactInAListing_withoutTakingAPriceForAPhone() {
        for (String text :
                java.util.List.of(
                        "Appelez le 0661223344.",
                        "Tél. 06 61 22 33 44",
                        "+212 661-22-33-44",
                        "0033612345678",
                        "nadia.i@gmail.com",
                        "https://wa.me/212661000333")) {
            assertThat(ContactMasker.inListing(text)).as(text).isTrue();
        }
        for (String text :
                java.util.List.of(
                        "Prix entre 1 200 000 - 1 300 000 MAD",
                        "2 000 000 1 300 000",
                        "Bel appartement.Meublé, 92 m², livré le 28/11/2026",
                        "Titre 06/12345, étage 3, 05 minutes de la plage")) {
            assertThat(ContactMasker.inListing(text)).as(text).isFalse();
        }
        assertThat(ContactMasker.inListing(null)).isFalse();
    }

    @Test
    void keepsDatesPricesAndSurfaces() {
        String text = "Visite le 28/11/2026 ou le 28.11.2026, prix 1 450 000 MAD, 92 m², 3 pièces";
        assertThat(ContactMasker.mask(text)).isEqualTo(text);
        assertThat(ContactMasker.mask(null)).isNull();
    }
}
