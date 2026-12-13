package com.example.backend.mandate;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class MandateDocumentServiceTest {

    @Test
    void html_escapesText_marksMissingValues_showsUnvalidatedNotice() {
        MandateDocumentService.Draft draft =
                new MandateDocumentService.Draft(
                        "Mandat <de> vente",
                        "Réf",
                        List.of(
                                new MandateDocumentService.Section(
                                        "Article 1",
                                        List.of(
                                                "Titre foncier : "
                                                        + MandateDocumentService.MISSING
                                                        + ".",
                                                "<script>alert(1)</script>"))));

        String html = MandateDocumentService.html(draft, false);

        assertThat(html)
                .contains("Mandat &lt;de&gt; vente")
                .contains("&lt;script&gt;alert(1)&lt;/script&gt;")
                .doesNotContain("<script>")
                .contains("<mark>[à compléter]</mark>")
                .contains("Modèle en attente de validation par un juriste");
        assertThat(MandateDocumentService.html(draft, true))
                .doesNotContain("Modèle en attente de validation");
    }

    @Test
    void sha256_isStable_andMoneyIsFrench() {
        assertThat(MandateDocumentService.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(MandateDocumentService.money(new BigDecimal("1450000")))
                .isEqualTo("1 450 000 MAD");
    }

    @Test
    void maskPhone_keepsPrefixAndLastTwoDigits() {
        assertThat(MandateSignatureService.maskPhone("+212 661 000 555"))
                .isEqualTo("+212•••••••55");
    }
}
