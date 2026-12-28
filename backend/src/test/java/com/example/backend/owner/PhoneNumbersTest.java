package com.example.backend.owner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** SF-31, R-QDD-01 : forme enregistrée d'un numéro et recherche d'un début de numéro. */
class PhoneNumbersTest {

    @Test
    void readableNumbersAreStoredInternationally() {
        assertThat(PhoneNumbers.canonical("06 12 34 56 78")).isEqualTo("+212612345678");
        assertThat(PhoneNumbers.canonical("0612.34-56(78)")).isEqualTo("+212612345678");
        assertThat(PhoneNumbers.canonical("00212612345678")).isEqualTo("+212612345678");
        assertThat(PhoneNumbers.canonical("+2120612345678")).isEqualTo("+212612345678");
        assertThat(PhoneNumbers.canonical("0033 6 12 34 56 78")).isEqualTo("+33612345678");
    }

    @Test
    void anUnreadableNumberIsKeptAsTyped_neverRefused() {
        assertThat(PhoneNumbers.canonical("  abc ")).isEqualTo("abc");
        assertThat(PhoneNumbers.canonical("12")).isEqualTo("12");
        assertThat(PhoneNumbers.isReadable("12")).isFalse();
        assertThat(PhoneNumbers.canonical("   ")).isNull();
        assertThat(PhoneNumbers.canonical(null)).isNull();
    }

    @Test
    void aTypedStartOfNumberIsSearchedInItsStoredForm() {
        assertThat(PhoneNumbers.searchForm("0612")).isEqualTo("+212612");
        assertThat(PhoneNumbers.searchForm("06 12 34")).isEqualTo("+212612" + "34");
        assertThat(PhoneNumbers.searchForm("00212 6")).isEqualTo("+2126");
        assertThat(PhoneNumbers.searchForm("Karim")).isEqualTo("Karim");
        assertThat(PhoneNumbers.searchForm("061")).isEqualTo("061");
    }
}
