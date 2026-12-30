package com.example.backend.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** SF-27 A7 : le modèle ne voit que des repères, l'agent relit les vrais noms. */
class NameMaskTest {

    private final NameMask mask = NameMask.numbered();

    @Test
    void aNameGoesOutAsATokenAndComesBack() {
        mask.register("Karim Alami", NameMask.CLIENT);
        String sent = mask.mask("Relance KARIM ALAMI, puis karim. M. Alami attend.");
        assertThat(sent).isEqualTo("Relance [client 1], puis [client 1]. M. [client 1] attend.");
        assertThat(mask.unmask("J'ai relancé [client 1].")).isEqualTo("J'ai relancé Karim Alami.");
    }

    @Test
    void accentsAndArabicPrefixesAreRecognised() {
        mask.register("Hélène Bénani", NameMask.CLIENT);
        mask.register("كريم العلمي", NameMask.CLIENT);
        assertThat(mask.mask("helene benani")).isEqualTo("[client 1]");
        assertThat(mask.mask("اتصل بكريم العلمي غدا")).doesNotContain("كريم").contains("[client 2]");
    }

    @Test
    void aFirstNameSharedByTwoClientsStaysAmbiguous() {
        mask.register("Karim Alami", NameMask.CLIENT);
        mask.register("Karim Tazi", NameMask.CLIENT);
        String sent = mask.mask("Appelle Karim, pas Tazi");
        assertThat(sent).isEqualTo("Appelle [client 3], pas [client 2]");
        assertThat(mask.unmask(sent)).isEqualTo("Appelle Karim, pas Karim Tazi");
    }

    @Test
    void wordsInsideOtherWordsAndCommonWordsStay() {
        mask.register("Ali Marché", NameMask.CLIENT);
        assertThat(mask.mask("La finalisation au marché")).isEqualTo("La finalisation au marché");
    }

    @Test
    void contactDetailsAreHiddenAndRestored() {
        String text = "Tél 06 12 34 56 78, a@b.ma, CIN BK123456, titre foncier n° 4521/C, 1 200 000 DH";
        String sent = mask.mask(text);
        assertThat(sent)
                .doesNotContain("06 12")
                .doesNotContain("a@b.ma")
                .doesNotContain("BK123456")
                .doesNotContain("4521")
                .contains("1 200 000 DH");
        assertThat(mask.unmask(sent)).isEqualTo(text);
    }

    @Test
    void anUnknownTokenIsNeverInvented() {
        assertThat(mask.unmask("Voyez [client 9] et [membre 4]."))
                .isEqualTo("Voyez ce client et ce membre.");
    }

    @Test
    void aTokenUsedAsLinkTextStaysALink() {
        mask.register("Karim Alami", NameMask.CLIENT);
        assertThat(mask.unmask("[client 1](/pro/dossiers/3)"))
                .isEqualTo("[Karim Alami](/pro/dossiers/3)");
        assertThat(mask.unmask("[[client 1]](/pro/dossiers/3)"))
                .isEqualTo("[Karim Alami](/pro/dossiers/3)");
    }

    @Test
    void toolResultsAreMaskedButLinksStay() {
        Object out =
                mask.maskResult(
                        Map.of(
                                "client", "Karim Alami",
                                "agent", "Nadia Idrissi",
                                "notes", "Karim veut un prêt, Nadia rappelle au 0612345678",
                                "lien", "/pro/dossiers/3",
                                "biens", List.of(Map.of("id", 4))));
        assertThat(out.toString())
                .doesNotContain("Karim")
                .doesNotContain("Nadia")
                .doesNotContain("0612345678")
                .contains("/pro/dossiers/3")
                .contains("[client 1]")
                .contains("[membre 1]");
        assertThat(mask.unmask(Map.of("texte", "[client 1]", "id", 3)))
                .containsEntry("texte", "Karim Alami")
                .containsEntry("id", 3);
    }

    @Test
    void letteredTokensCarryNoNumber() {
        NameMask letters = NameMask.lettered();
        letters.register("Karim Alami", "acheteur");
        assertThat(letters.mask("Karim Alami, 0612345678")).doesNotContainPattern("\\d");
    }

    @Test
    void aClientNamedAfterAnOrdinaryWordDoesNotHideTheQuestion() {
        mask.register("Tâche Essai", NameMask.CLIENT);
        mask.register("Agent Benjelloun", NameMask.CLIENT);
        assertThat(mask.mask("Crée une tâche de rappel pour l'agent, un essai"))
                .isEqualTo("Crée une tâche de rappel pour l'agent, un essai");
        // Le nom complet, et la partie qui n'est pas un mot courant, restent masqués.
        assertThat(mask.mask("Appelle Tâche Essai puis Benjelloun"))
                .isEqualTo("Appelle [client 1] puis [client 2]");
    }

    @Test
    void theFieldNamesOfAResultAreNeverMasked() {
        mask.register("Karim Statutaire", NameMask.CLIENT);
        assertThat(mask.mask("{\"statutaire\":\"Karim\"}"))
                .isEqualTo("{\"statutaire\":\"[client 1]\"}");
    }

    /** Un nom tapé en partie, ou à l'envers, vaut un seul repère : la recherche le retrouve. */
    @Test
    void aPartialOrReversedNameIsOneToken() {
        NameMask mask = NameMask.numbered();
        mask.register("Fatima Zahra Bennani", NameMask.CLIENT);
        mask.register("Karim El Amrani", NameMask.CLIENT);
        mask.register("Parcours Assistant 1798629830199 MJ2K", NameMask.CLIENT);

        assertThat(mask.mask("Où en est Fatima Zahra ?")).isEqualTo("Où en est [client 1] ?");
        assertThat(mask.mask("Bennani Fatima Zahra")).isEqualTo("[client 1]");
        assertThat(mask.mask("le dossier de El Amrani")).isEqualTo("le dossier de [client 2]");
        assertThat(mask.mask("Amrani Karim")).isEqualTo("[client 2]");
        assertThat(mask.mask("« Parcours Assistant 1798629830199 »")).isEqualTo("« [client 3] »");
        assertThat(mask.mask("Karim et Fatima")).isEqualTo("[client 2] et [client 1]");
        assertThat(mask.unmask(mask.mask("Fatima Zahra"))).isEqualTo("Fatima Zahra Bennani");
    }

    /** Un morceau de nom porté par deux clients ne désigne ni l'un ni l'autre. */
    @Test
    void aPartSharedByTwoClientsStaysAsTyped() {
        NameMask mask = NameMask.numbered();
        mask.register("Fatima Zahra Bennani", NameMask.CLIENT);
        mask.register("Fatima Zahra Idrissi", NameMask.CLIENT);

        String masked = mask.mask("Où en est Fatima Zahra ?");
        assertThat(masked).doesNotContain("Fatima").doesNotContain("Zahra");
        assertThat(mask.unmask(masked)).isEqualTo("Où en est Fatima Zahra ?");
        assertThat(mask.unmask(mask.mask("Zahra Idrissi"))).isEqualTo("Fatima Zahra Idrissi");
    }
}
