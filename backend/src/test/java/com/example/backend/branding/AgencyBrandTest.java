package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class AgencyBrandTest {

    private static AgencyBrand brand(boolean logo) {
        return new AgencyBrand(
                "ORG-1",
                "k3m9p2qa",
                "Agence du Détroit & Fils",
                true,
                "12, avenue Mohammed VI",
                "Tanger",
                "+212 539 00 11 22",
                "contact@detroit.ma",
                "https://detroit.ma",
                logo,
                LocalDateTime.of(2026, 12, 1, 10, 0));
    }

    @Test
    void pathIsTheSlugOfTheNameFollowedByTheKey() {
        assertThat(brand(false).path()).isEqualTo("/agences/agence-du-detroit-fils-k3m9p2qa");
        assertThat(AgencyBrand.slug("  Ça & là — Immo  ")).isEqualTo("ca-la-immo");
        assertThat(AgencyBrand.slug("وكالة")).isEmpty();
        assertThat(AgencyBrand.keyOf("agence-du-detroit-fils-k3m9p2qa")).isEqualTo("k3m9p2qa");
        assertThat(AgencyBrand.keyOf("K3M9P2QA")).isEqualTo("k3m9p2qa");
    }

    @Test
    void anAgencyWithoutKeyHasNoPageAndNoPublicLogo() {
        AgencyBrand b =
                new AgencyBrand("O", null, "X", false, null, null, null, null, null, true, null);
        assertThat(b.path()).isNull();
        assertThat(b.logoPath()).isNull();
        assertThat(brand(true).logoPath()).startsWith("/api/v1/portal/agences/k3m9p2qa/logo?v=");
        assertThat(brand(false).logoPath()).isNull();
    }

    @Test
    void theEmailCarriesTheLogoTheContactDetailsAndEscapedText() {
        AgencyBrand b = brand(true);
        String html =
                AgencyEmailLayout.html(
                        b,
                        "https://afroware.app/api/v1/portal/agences/k3m9p2qa/logo?v=1",
                        "https://afroware.app" + b.path(),
                        "Bonjour <Sara>,\nvotre visite : https://afroware.app/visite/abc.\n\nÀ bientôt");
        assertThat(html)
                .contains(
                        "<img src=\"https://afroware.app/api/v1/portal/agences/k3m9p2qa/logo?v=1\"")
                .contains("alt=\"Agence du Détroit &amp; Fils\"")
                .contains("Bonjour &lt;Sara&gt;,<br>")
                .contains("<a href=\"https://afroware.app/visite/abc\"")
                .contains("href=\"tel:+212539001122\"")
                .contains("mailto:contact@detroit.ma")
                .contains(">detroit.ma</a>")
                .contains("12, avenue Mohammed VI, Tanger")
                .doesNotContain("<Sara>");
        assertThat(AgencyEmailLayout.signature(b))
                .containsExactly(
                        "Agence du Détroit & Fils",
                        "12, avenue Mohammed VI, Tanger",
                        "+212 539 00 11 22",
                        "contact@detroit.ma",
                        "https://detroit.ma");
    }

    @Test
    void withoutABrandTheEmailIsPlainButStillHasItsText() {
        String html = AgencyEmailLayout.html(null, null, null, "Bonjour");
        assertThat(html)
                .contains("<p style=\"margin:0 0 14px;\">Bonjour</p>")
                .doesNotContain("<img");
    }

    @Test
    void theLetterheadNamesTheAgencyWithOrWithoutLogo() {
        String withLogo = AgencyLetterhead.html(brand(true), "data:image/png;base64,AAA");
        assertThat(withLogo)
                .contains("<img src=\"data:image/png;base64,AAA\"")
                .contains("<strong>Agence du Détroit &amp; Fils</strong>")
                .contains("detroit.ma");
        String withoutLogo = AgencyLetterhead.html(brand(false), null);
        assertThat(withoutLogo).contains("<div class=\"lh-name\">").doesNotContain("<img");
        assertThat(AgencyLetterhead.html(null, null)).isEmpty();
    }
}
