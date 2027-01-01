package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.valuation.ValuationPitch.Facts;
import com.example.backend.valuation.ValuationPitch.Rejection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Argumentaire d'une estimation (SF-33, EX-AGT-087) : le texte sans IA, ce que le modèle reçoit et
 * le garde-fou qui relit son texte.
 */
class ValuationPitchTest {

    private static final List<String> OTHERS = List.of("Rivale Immo", "Agence Détroit S.A.R.L.");

    /** 100 m² au 4e avec ascenseur, bon état, neuf comparables dans le quartier. */
    private static Facts sale() {
        return new Facts(
                false,
                "Appartement",
                "Tanger",
                "Malabata",
                ValuationRules.Scope.DISTRICT,
                100,
                ValuationRules.FloorBand.HIGH_LIFT,
                "bon_etat",
                1_320_000,
                1_440_000,
                1_560_000,
                14_400,
                9,
                ValuationRules.Reliability.GOOD,
                List.of(
                        new ValuationRules.Correction("SURFACE", -0.5, null, 98.0),
                        new ValuationRules.Correction("FLOOR", 1.5, "HIGH_LIFT", null),
                        new ValuationRules.Correction("CONDITION", 0, "bon_etat", null)));
    }

    private static Facts rent() {
        return new Facts(
                true,
                "Appartement",
                "Tanger",
                null,
                ValuationRules.Scope.CITY,
                80,
                null,
                null,
                6_400,
                7_200,
                8_000,
                90,
                5,
                ValuationRules.Reliability.LOW,
                List.of(
                        new ValuationRules.Correction("SURFACE", 0, null, 80.0),
                        new ValuationRules.Correction("FLOOR", 0, null, null),
                        new ValuationRules.Correction("CONDITION", 0, null, null)));
    }

    private static String spaces(String text) {
        return text.replace('\u00a0', ' ');
    }

    // ── Texte sans IA ─────────────────────────────────────────────────────────

    @Test
    void thePlainTextStatesTheRangeTheZoneAndTheCorrectionsThatApply() {
        assertThat(spaces(ValuationPitch.plain(sale())))
                .isEqualTo(
                        "Le bien est estimé entre 1 320 000 et 1 560 000 MAD, avec une médiane de"
                                + " 1 440 000 MAD, soit 14 400 MAD par m². Le calcul s’appuie sur 9"
                                + " annonces comparables dans le quartier Malabata. Corrections"
                                + " appliquées : surface −0,5 %, étage +1,5 %.");
    }

    @Test
    void thePlainTextOfARentSaysPerMonthAndTheCity() {
        assertThat(spaces(ValuationPitch.plain(rent())))
                .isEqualTo(
                        "Le loyer du bien est estimé entre 6 400 et 8 000 MAD par mois, avec une"
                                + " médiane de 7 200 MAD, soit 90 MAD par m² par mois. Le calcul"
                                + " s’appuie sur 5 annonces comparables dans la ville de Tanger."
                                + " Aucune correction de surface, d’étage ou d’état ne s’applique.");
    }

    /** Le texte sans IA ne porte que des nombres du calcul : il passe son propre garde-fou. */
    @Test
    void thePlainTextPassesTheGuard() {
        assertThat(ValuationPitch.check(ValuationPitch.plain(sale()), sale(), OTHERS)).isEmpty();
        assertThat(ValuationPitch.check(ValuationPitch.plain(rent()), rent(), OTHERS)).isEmpty();
    }

    // ── Ce que le modèle reçoit ───────────────────────────────────────────────

    /** R-IA-08 : le calcul et rien d'autre. Aucune annonce comparable, aucun identifiant. */
    @Test
    void theModelReceivesTheCalculationAndNothingElse() {
        Map<String, Object> body = ValuationPitch.modelBody(sale());

        assertThat(body.keySet())
                .containsExactly(
                        "type_bien",
                        "transaction",
                        "ville",
                        "quartier",
                        "zone",
                        "surface",
                        "etage",
                        "etat",
                        "fourchette_basse",
                        "mediane",
                        "fourchette_haute",
                        "prix_m2",
                        "devise",
                        "comparables",
                        "fiabilite",
                        "corrections");
        assertThat(body)
                .containsEntry("transaction", "vente")
                .containsEntry("zone", "quartier")
                .containsEntry("etage", "4e étage ou plus, avec ascenseur")
                .containsEntry("etat", "bon état")
                .containsEntry("mediane", 1_440_000L)
                .containsEntry("comparables", 9)
                .containsEntry("fiabilite", "bonne");
        assertThat(body.get("corrections").toString())
                .contains("nom=surface", "pourcentage=-0.5", "98 m²", "nom=étage", "nom=état");

        Map<String, Object> rent = ValuationPitch.modelBody(rent());
        assertThat(rent.keySet()).doesNotContain("quartier", "etage", "etat");
        assertThat(rent)
                .containsEntry("transaction", "location")
                .containsEntry("zone", "ville")
                .containsEntry("fiabilite", "faible");
    }

    // ── Garde-fou ─────────────────────────────────────────────────────────────

    @Test
    void aTextThatOnlyCitesTheCalculationIsKept() {
        String text =
                "Cet appartement de 100 m² au 4e étage se situe au cœur de la fourchette observée à"
                        + " Malabata, entre 1 320 000 et 1 560 000 MAD. Sa surface, proche de la"
                        + " médiane de 98 m² des 9 biens comparables, soutient un prix affiché autour"
                        + " de 1,44 million de dirhams, soit 14 400 MAD par m². L’étage élevé, avec"
                        + " ascenseur, ajoute 1,5 % ; la surface retire 0,5 %.";

        assertThat(ValuationPitch.check(text, sale(), OTHERS)).isEmpty();
    }

    /** CA-AGT-045 : un montant absent du calcul écarte le texte. */
    @Test
    void anAmountThatIsNotInTheCalculationDiscardsTheText() {
        assertThat(ValuationPitch.check("Le bien peut se vendre 1 500 000 MAD.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        // Arrondi de la médiane : 1,4 million n'est pas 1 440 000.
        assertThat(ValuationPitch.check("Autour de 1,4 million de dirhams.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        assertThat(ValuationPitch.check("Soit 14.500 MAD par m².", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        // 7 200 est la médiane du loyer ; « 7 200 k » en est mille fois le montant.
        assertThat(ValuationPitch.check("Une médiane de 7 200 MAD.", rent(), OTHERS)).isEmpty();
        assertThat(ValuationPitch.check("Une médiane de 7 200 k MAD.", rent(), OTHERS))
                .contains(Rejection.AMOUNT);
        // En toutes lettres et en chiffres arabes : le montant est lu, ou le texte écarté.
        assertThat(ValuationPitch.check("Près d’un million et demi de dirhams.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        assertThat(ValuationPitch.check("Environ ١٥٠٠٠٠٠ درهم.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
    }

    /**
     * Plus strict que le montant : une année, un délai ou un pourcentage inventé écartent aussi.
     */
    @Test
    void anyNumberThatIsNotInTheCalculationDiscardsTheText() {
        assertThat(ValuationPitch.check("Un bien construit en 2019.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        assertThat(ValuationPitch.check("Vendu en 3 mois.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        assertThat(ValuationPitch.check("Une marge de négociation de 5 %.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        assertThat(ValuationPitch.check("Voir l’annonce 48213.", sale(), OTHERS))
                .contains(Rejection.AMOUNT);
        // Les étages ne sont permis que tels que le modèle les a reçus.
        assertThat(ValuationPitch.check("Au 4e étage, avec ascenseur.", sale(), OTHERS)).isEmpty();
        assertThat(ValuationPitch.check("Au 4e étage, avec ascenseur.", rent(), OTHERS))
                .contains(Rejection.AMOUNT);
    }

    /** EX-AGT-087 : le nom d'un autre annonceur, quelle que soit sa casse, ou d'un portail. */
    @Test
    void theNameOfAnotherAdvertiserOrOfAPortalDiscardsTheText() {
        assertThat(
                        ValuationPitch.check(
                                "Mieux placé que les biens de RIVALE IMMO.", sale(), OTHERS))
                .contains(Rejection.ADVERTISER);
        // Sans accent, et sans la forme juridique que le nom enregistré porte.
        assertThat(ValuationPitch.check("L’agence Detroit affiche plus cher.", sale(), OTHERS))
                .contains(Rejection.ADVERTISER);
        assertThat(
                        ValuationPitch.check(
                                "Selon l’agence detroit s.a.r.l, le quartier monte.",
                                sale(),
                                OTHERS))
                .contains(Rejection.ADVERTISER);
        assertThat(ValuationPitch.check("Une agence du détroit le confirme.", sale(), OTHERS))
                .isEmpty();
        assertThat(ValuationPitch.check("Des prix relevés sur Mubawab.", sale(), OTHERS))
                .contains(Rejection.ADVERTISER);
        // Une agence qui porte le nom du quartier ou de la ville n'écarte pas le texte.
        assertThat(
                        ValuationPitch.check(
                                "Un bien bien situé à Malabata, à Tanger.",
                                sale(),
                                List.of("Malabata", "Tanger", "AB")))
                .isEmpty();
    }

    @Test
    void aLinkAnAddressOrAPhoneNumberDiscardsTheText() {
        assertThat(ValuationPitch.check("Détail sur https://exemple.ma/a.", sale(), OTHERS))
                .contains(Rejection.CONTACT);
        assertThat(ValuationPitch.check("Détail sur rivale-immo.ma.", sale(), OTHERS))
                .contains(Rejection.CONTACT);
        assertThat(ValuationPitch.check("Écrivez à contact@rivale.ma.", sale(), OTHERS))
                .contains(Rejection.CONTACT);
        assertThat(ValuationPitch.check("Appelez le 06 12 34 56 78.", sale(), OTHERS))
                .contains(Rejection.CONTACT);
        assertThat(ValuationPitch.check("Appelez le +212 612 345 678.", sale(), OTHERS))
                .contains(Rejection.CONTACT);
    }

    @Test
    void anEmptyOrTooLongTextIsDiscarded() {
        assertThat(ValuationPitch.check("  ", sale(), OTHERS)).contains(Rejection.LENGTH);
        assertThat(ValuationPitch.check(null, sale(), OTHERS)).contains(Rejection.LENGTH);
        assertThat(
                        ValuationPitch.check(
                                "Un bien. ".repeat(ValuationPitch.MAX_CHARS / 9 + 1),
                                sale(),
                                OTHERS))
                .contains(Rejection.LENGTH);
    }

    @Test
    void numbersAreReadWithTheirSeparatorsAndUnits() {
        assertThat(ValuationPitch.numbersIn("1 440 000 MAD, 14.400 MAD, 0,5 %, 1,44 million"))
                .containsExactly(1_440_000d, 14_400d, 0.5, 1_440_000d);
        assertThat(ValuationPitch.numbersIn("1\u202f320\u00a0000 puis 98,5 m²"))
                .containsExactly(1_320_000d, 98.5);
    }
}
