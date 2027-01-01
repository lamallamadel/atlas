package com.example.backend.listingalert;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.listingalert.ListingAlertRules.Facts;
import com.example.backend.listingalert.ListingAlertRules.Feed;
import com.example.backend.listingalert.ListingAlertRules.Finding;
import com.example.backend.listingalert.ListingAlertRules.NightFacts;
import com.example.backend.listingalert.ListingAlertRules.Portal;
import com.example.backend.listingalert.ListingAlertRules.PriceRange;
import com.example.backend.listingalert.ListingAlertRules.Twin;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Contrôles de diffusion sans IA (SF-33, EX-AGT-100) : des faits, des constats. */
class ListingAlertRulesTest {

    private static final PriceRange DISTRICT =
            new PriceRange(new BigDecimal("620000"), new BigDecimal("790000"), "Maârif", 5);

    private static Facts facts(
            Set<String> empty,
            Set<Portal> portals,
            int photos,
            Twin twin,
            String price,
            PriceRange range) {
        return new Facts(
                empty,
                portals,
                photos,
                3,
                twin,
                price == null ? null : new BigDecimal(price),
                range,
                40);
    }

    private static Finding only(List<Finding> findings, ListingAlertKind kind) {
        assertThat(findings).extracting(Finding::kind).containsExactly(kind);
        return findings.get(0);
    }

    @Test
    void aCompleteAnnonceInsideTheRangeRaisesNothing() {
        assertThat(
                        ListingAlertRules.check(
                                facts(
                                        Set.of(),
                                        Set.of(Portal.MUBAWAB, Portal.AVITO),
                                        3,
                                        null,
                                        "700000",
                                        DISTRICT)))
                .isEmpty();
    }

    /** CA-AGT-048 : sans photo et à un prix triple de la médiane, deux alertes. */
    @Test
    void noPhotoAndATriplePriceRaiseTwoAlerts() {
        List<Finding> findings =
                ListingAlertRules.check(facts(Set.of(), Set.of(), 0, null, "2100000", DISTRICT));

        assertThat(findings)
                .extracting(Finding::kind)
                .containsExactly(ListingAlertKind.PHOTOS, ListingAlertKind.PRICE_OUTLIER);
        assertThat(findings.get(0).detail()).containsEntry("count", 0).containsEntry("min", 3);
        assertThat(findings.get(1).detail())
                .containsEntry("direction", "ABOVE")
                .containsEntry("low", new BigDecimal("620000"))
                .containsEntry("high", new BigDecimal("790000"))
                .containsEntry("area", "Maârif")
                .containsEntry("percent", 40);
    }

    @Test
    void thePriceIsAnOutlierOnlyBeyondFortyPercentOfTheRange() {
        // Haut de fourchette 790 000 : la limite est 1 106 000 ; bas 620 000 : la limite est 372
        // 000.
        assertThat(ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, "1106000", DISTRICT)))
                .isEmpty();
        assertThat(
                        only(
                                        ListingAlertRules.check(
                                                facts(
                                                        Set.of(), Set.of(), 3, null, "1106001",
                                                        DISTRICT)),
                                        ListingAlertKind.PRICE_OUTLIER)
                                .signature())
                .isEqualTo("ABOVE:1106001");
        assertThat(ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, "372000", DISTRICT)))
                .isEmpty();
        assertThat(
                        only(
                                        ListingAlertRules.check(
                                                facts(
                                                        Set.of(), Set.of(), 3, null, "371999",
                                                        DISTRICT)),
                                        ListingAlertKind.PRICE_OUTLIER)
                                .detail())
                .containsEntry("direction", "BELOW");
    }

    @Test
    void withoutADistrictRangeOrAPriceThereIsNoPriceAlert() {
        assertThat(ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, "9000000", null)))
                .isEmpty();
        assertThat(ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, null, DISTRICT)))
                .isEmpty();
    }

    /** La signature du prix ne dépend pas de la fourchette : ignorée, l'alerte ne revient pas. */
    @Test
    void thePriceSignatureIgnoresAMovingRange() {
        PriceRange moved =
                new PriceRange(new BigDecimal("600000"), new BigDecimal("800000"), "Maârif", 7);
        String before =
                ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, "1950000.00", DISTRICT))
                        .get(0)
                        .signature();
        String after =
                ListingAlertRules.check(facts(Set.of(), Set.of(), 3, null, "1950000", moved))
                        .get(0)
                        .signature();
        assertThat(before).isEqualTo(after).isEqualTo("ABOVE:1950000");
    }

    @Test
    void aFieldIsMissingOnlyForThePortalsWhoseFeedWritesIt() {
        Set<String> empty = Set.of("SURFACE", "DESCRIPTION");

        // Sans flux, aucun portail n'attend ce champ.
        assertThat(ListingAlertRules.check(facts(empty, Set.of(), 3, null, "700000", DISTRICT)))
                .isEmpty();

        Finding both =
                only(
                        ListingAlertRules.check(
                                facts(
                                        empty,
                                        Set.of(Portal.MUBAWAB, Portal.AVITO),
                                        3,
                                        null,
                                        "700000",
                                        DISTRICT)),
                        ListingAlertKind.MISSING_FIELD);
        assertThat(both.signature()).isEqualTo("MUBAWAB:DESCRIPTION,SURFACE|AVITO:DESCRIPTION");
        assertThat(both.detail())
                .containsEntry(
                        "portals",
                        List.of(
                                Map.of(
                                        "portal",
                                        "MUBAWAB",
                                        "fields",
                                        List.of("DESCRIPTION", "SURFACE")),
                                Map.of("portal", "AVITO", "fields", List.of("DESCRIPTION"))));

        // Le flux d'Avito n'écrit pas la surface.
        assertThat(
                        ListingAlertRules.check(
                                facts(
                                        Set.of("SURFACE"),
                                        Set.of(Portal.AVITO),
                                        3,
                                        null,
                                        "700000",
                                        DISTRICT)))
                .isEmpty();
    }

    @Test
    void photosBelowTheMinimumRaiseAnAlertAndAZeroMinimumNever() {
        assertThat(
                        only(
                                        ListingAlertRules.check(
                                                facts(Set.of(), Set.of(), 2, null, null, null)),
                                        ListingAlertKind.PHOTOS)
                                .signature())
                .isEqualTo("2/3");
        assertThat(
                        ListingAlertRules.check(
                                new Facts(Set.of(), Set.of(), 0, 0, null, null, null, 40)))
                .isEmpty();
    }

    @Test
    void anOlderTwinRaisesADuplicateAlertNamingIt() {
        Finding f =
                only(
                        ListingAlertRules.check(
                                facts(
                                        Set.of(),
                                        Set.of(),
                                        3,
                                        new Twin(1820L, "Appartement Maârif"),
                                        null,
                                        null)),
                        ListingAlertKind.DUPLICATE);
        assertThat(f.signature()).isEqualTo("annonce:1820");
        assertThat(f.detail())
                .containsEntry("annonceId", 1820L)
                .containsEntry("title", "Appartement Maârif");
    }

    @Test
    void addressesCompareWithoutCaseNorExtraSpaces() {
        assertThat(ListingAlertRules.normalize("  12  Rue  des Orangers "))
                .isEqualTo(ListingAlertRules.normalize("12 rue des orangers"));
        assertThat(ListingAlertRules.normalize(null)).isEmpty();
    }

    /**
     * Un détail relu de la base se compare à celui du contrôle, quel que soit le type des nombres.
     */
    @Test
    void aDetailReadBackFromTheDatabaseComparesEqual() {
        Map<String, Object> written =
                Map.of(
                        "price",
                        new BigDecimal("1950000.00"),
                        "annonceId",
                        1820L,
                        "fields",
                        List.of("A"));
        Map<String, Object> readBack =
                Map.of("annonceId", 1820, "fields", List.of("A"), "price", 1950000.0d);
        assertThat(ListingAlertRules.canonical(written))
                .isEqualTo(ListingAlertRules.canonical(readBack));
        assertThat(ListingAlertRules.canonical(Map.of("price", 1950001)))
                .isNotEqualTo(ListingAlertRules.canonical(Map.of("price", 1950000)));
    }

    // ── Contrôle de nuit (EX-AGT-101, CA-AGT-049) ─────────────────────────────

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 28, 3, 30);

    /** CA-AGT-049 : un flux lu il y a 49 heures est signalé ; à 47 heures, non. */
    @Test
    void aFeedReadFortyNineHoursAgoIsStale() {
        Finding f =
                ListingAlertRules.feedStale(
                                new Feed(Portal.AVITO, NOW.minusDays(60), NOW.minusHours(49)), NOW)
                        .orElseThrow();
        assertThat(f.kind()).isEqualTo(ListingAlertKind.FEED_STALE);
        assertThat(f.kind().severity()).isEqualTo(ListingAlertSeverity.HIGH);
        assertThat(f.signature()).isEqualTo("read:" + NOW.minusHours(49));
        assertThat(f.detail())
                .containsEntry("portal", "AVITO")
                .containsEntry("lastFetchedAt", NOW.minusHours(49).toString())
                .containsEntry("hours", 48);

        assertThat(
                        ListingAlertRules.feedStale(
                                new Feed(Portal.AVITO, NOW.minusDays(60), NOW.minusHours(47)), NOW))
                .isEmpty();
    }

    /** Un flux jamais lu n'est signalé que s'il existe depuis plus de 48 heures. */
    @Test
    void aFeedNeverReadIsStaleOnlyOnceItIsOldEnough() {
        Finding f =
                ListingAlertRules.feedStale(new Feed(Portal.MUBAWAB, NOW.minusHours(49), null), NOW)
                        .orElseThrow();
        assertThat(f.signature()).isEqualTo("never");
        assertThat(f.detail()).containsEntry("lastFetchedAt", null);

        assertThat(
                        ListingAlertRules.feedStale(
                                new Feed(Portal.MUBAWAB, NOW.minusHours(2), null), NOW))
                .isEmpty();
    }

    /** CA-AGT-049 : un dossier gagné sur une annonce publiée, et rien d'autre à lui reprocher. */
    @Test
    void aWonDossierRaisesSoldStillPublishedAlone() {
        List<Finding> found =
                ListingAlertRules.night(new NightFacts(77L, NOW.minusDays(90), 0, NOW));
        Finding f = only(found, ListingAlertKind.SOLD_STILL_PUBLISHED);
        assertThat(f.kind().severity()).isEqualTo(ListingAlertSeverity.HIGH);
        assertThat(f.signature()).isEqualTo("dossier:77");
        assertThat(f.detail()).containsEntry("dossierId", 77L);
    }

    /** CA-AGT-049 : 31 jours sans demande ; pas à 29 jours, pas avec une demande. */
    @Test
    void thirtyOneDaysWithoutARequestIsRaised() {
        Finding f =
                only(
                        ListingAlertRules.night(new NightFacts(null, NOW.minusDays(31), 0, NOW)),
                        ListingAlertKind.NO_REQUEST_30D);
        assertThat(f.kind().severity()).isEqualTo(ListingAlertSeverity.LOW);
        assertThat(f.signature()).isEqualTo("published:2026-11-27");
        assertThat(f.detail()).containsEntry("publishedAt", "2026-11-27").containsEntry("days", 30);

        assertThat(ListingAlertRules.night(new NightFacts(null, NOW.minusDays(29), 0, NOW)))
                .isEmpty();
        assertThat(ListingAlertRules.night(new NightFacts(null, NOW.minusDays(31), 1, NOW)))
                .isEmpty();
        assertThat(ListingAlertRules.night(new NightFacts(null, null, 0, NOW))).isEmpty();
    }
}
