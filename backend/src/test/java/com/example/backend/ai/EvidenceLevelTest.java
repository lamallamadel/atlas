package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** SF-27 A9. */
class EvidenceLevelTest {

    @Test
    void onlyTheClientsWordsConfirmedByTheRulesAreVerified() {
        assertThat(EvidenceLevel.of("whatsapp", true, false)).isEqualTo(EvidenceLevel.VERIFIED);
        assertThat(EvidenceLevel.of("whatsapp", false, false)).isEqualTo(EvidenceLevel.LIKELY);
        assertThat(EvidenceLevel.of("notes", true, false)).isEqualTo(EvidenceLevel.POSSIBLE);
        assertThat(EvidenceLevel.of("whatsapp", true, true)).isEqualTo(EvidenceLevel.POSSIBLE);
        assertThat(EvidenceLevel.of(null, true, false)).isEqualTo(EvidenceLevel.POSSIBLE);
    }
}
