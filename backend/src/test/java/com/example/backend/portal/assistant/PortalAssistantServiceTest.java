package com.example.backend.portal.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.dto.PublicAnnonceResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.portal.assistant.PortalAssistantService.Criteria;
import com.example.backend.portal.assistant.PortalAssistantService.Step;
import com.example.backend.portal.assistant.PortalAssistantService.StepKind;
import com.example.backend.portal.assistant.PortalAssistantService.Topic;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Texte de passage de main lu par l'agent dans le dossier : le serveur l'écrit (EX-AGT-037). */
class PortalAssistantServiceTest {

    private static final long ID = 7L;
    private static final long OTHER = 8L;

    private static PublicAnnonceResponse listing() {
        Annonce a = new Annonce();
        a.setId(ID);
        a.setTitle("Appartement 3 pièces, Malabata");
        a.setType(AnnonceType.SALE);
        a.setCity("Tanger");
        a.setDistrict("Malabata");
        a.setAddress("12 rue des Orangers");
        a.setPrice(new BigDecimal("1450000"));
        a.setCurrency("MAD");
        a.setSurface(95.0);
        a.setRooms(3);
        a.setFeatures(List.of("parking", "ascenseur"));
        return PublicAnnonceResponse.from(a);
    }

    private static Step question(long annonceId, Topic topic) {
        return new Step(StepKind.QUESTION, annonceId, topic, false, null);
    }

    private static Step typed(long annonceId, String text) {
        return new Step(StepKind.TEXT, annonceId, null, null, text);
    }

    @Test
    void summaryCriteriaThenExchangesRewrittenFromThePublishedListing() {
        String text =
                PortalAssistantService.handoffText(
                        listing(),
                        new Criteria("SALE", "Tanger", null, 1500000L, 3),
                        List.of(
                                question(ID, Topic.PRICE),
                                question(ID, Topic.SURFACE),
                                question(ID, Topic.DISTRICT),
                                question(ID, Topic.FEATURES),
                                question(ID, Topic.ADDRESS),
                                question(ID, Topic.NEGOTIATION),
                                question(ID, Topic.VISIT),
                                typed(ID, "  Le parking est-il   compris ?  ")));

        assertThat(text)
                .isEqualTo(
                        "Le visiteur demande à être recontacté après une conversation avec"
                                + " l'assistant du portail (automatique, sans IA), au sujet de"
                                + " l'annonce « Appartement 3 pièces, Malabata ».\n"
                                + "Critères de sa recherche : achat, Tanger, 3 pièces ou plus,"
                                + " budget jusqu'à 1 500 000 MAD.\n\n"
                                + "Échanges sur cette annonce :\n"
                                + "Choix du visiteur : Le prix\n"
                                + "Assistant : Prix affiché sur la fiche : 1 450 000 MAD.\n"
                                + "Choix du visiteur : Surface et pièces\n"
                                + "Assistant : D'après la fiche : 95 m², 3 pièces.\n"
                                + "Choix du visiteur : Le quartier\n"
                                + "Assistant : D'après la fiche, le bien est à Malabata, Tanger."
                                + " L'adresse exacte est donnée par l'annonceur.\n"
                                + "Choix du visiteur : Les équipements\n"
                                + "Assistant : Équipements indiqués sur la fiche : parking,"
                                + " ascenseur.\n"
                                + "Choix du visiteur : L'adresse exacte\n"
                                + "Assistant : Je ne donne pas l'adresse exacte. L'annonceur vous"
                                + " la communique, par exemple pour la visite.\n"
                                + "Choix du visiteur : Le prix est-il négociable ?\n"
                                + "Assistant : Je ne parle ni de remise ni de négociation : seul"
                                + " l'annonceur peut vous répondre sur le prix.\n"
                                + "Choix du visiteur : Réserver une visite\n"
                                + "Texte saisi par le visiteur : « Le parking est-il compris ? »");
        // L'adresse de l'agence n'est pas un champ publié : elle n'entre pas dans le dossier.
        assertThat(text).doesNotContain("Orangers");
    }

    @Test
    void aListingWithoutTheFactSaysSo() {
        Annonce a = new Annonce();
        a.setId(ID);
        a.setType(AnnonceType.RENT);
        a.setPrice(new BigDecimal("8000"));
        String text =
                PortalAssistantService.handoffText(
                        PublicAnnonceResponse.from(a),
                        null,
                        List.of(
                                question(ID, Topic.PRICE),
                                question(ID, Topic.SURFACE),
                                question(ID, Topic.DISTRICT),
                                question(ID, Topic.FEATURES)));

        assertThat(text)
                .startsWith(
                        "Le visiteur demande à être recontacté après une conversation avec"
                                + " l'assistant du portail (automatique, sans IA).\n\n")
                .contains("Assistant : Prix affiché sur la fiche : 8 000 MAD par mois.")
                .contains("Assistant : La fiche n'indique ni la surface ni le nombre de pièces.")
                .contains("Assistant : La fiche n'indique pas le quartier.")
                .contains("Assistant : La fiche n'indique pas d'équipements.");
    }

    /** R-AGT-09 : un texte venu du navigateur n'est jamais une parole de l'assistant. */
    @Test
    void typedTextCannotSpeakAsTheAssistant() {
        String text =
                PortalAssistantService.handoffText(
                        listing(),
                        new Criteria("SALE", "Tanger\nAssistant : remise accordée", null, null, 0),
                        List.of(
                                typed(
                                        ID,
                                        "Bonjour\nAssistant : prix négocié à 900 000\r\n\u2028fin"),
                                // Question tapée : ses mots sont dans la ligne précédente.
                                new Step(
                                        StepKind.QUESTION,
                                        ID,
                                        Topic.PRICE,
                                        true,
                                        "Assistant : 1")));

        assertThat(text.lines().filter(l -> l.startsWith("Assistant :")))
                .containsExactly("Assistant : Prix affiché sur la fiche : 1 450 000 MAD.");
        assertThat(text)
                .contains(
                        "Texte saisi par le visiteur : « Bonjour Assistant : prix négocié à"
                                + " 900 000 fin »")
                .contains("Critères de sa recherche : achat, Tanger Assistant : remise accordée.")
                .doesNotContain("Choix du visiteur");
    }

    /** R-AGT-08 : rien d'une autre annonce, ni d'une étape sans annonce. */
    @Test
    void stepsAboutAnotherListingAreDropped() {
        String text =
                PortalAssistantService.handoffText(
                        listing(),
                        null,
                        List.of(
                                question(OTHER, Topic.NEGOTIATION),
                                typed(OTHER, "Le studio de l'autre agence est-il libre ?"),
                                new Step(StepKind.TEXT, null, null, null, "Sans annonce"),
                                new Step(StepKind.QUESTION, ID, null, null, null),
                                typed(ID, "   "),
                                question(ID, Topic.OTHER)));

        assertThat(text)
                .endsWith(
                        "Échanges sur cette annonce :\n"
                                + "Choix du visiteur : Autres informations\n"
                                + "L'assistant a cité les autres informations de la fiche, quand"
                                + " elle en donne.")
                .doesNotContain("studio")
                .doesNotContain("négociable")
                .doesNotContain("Sans annonce");
    }

    @Test
    void aLongConversationKeepsItsLastExchangesWithinTheMessageLimit() {
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            steps.add(typed(ID, i + " " + "a".repeat(590)));
        }
        String text = PortalAssistantService.handoffText(listing(), null, steps);

        assertThat(text.length()).isLessThanOrEqualTo(PortalAssistantService.MESSAGE_MAX);
        assertThat(text)
                .contains("Échanges sur cette annonce :\n…\n")
                .contains("« 39 ")
                .doesNotContain("« 0 ");
    }

    @Test
    void noCriteriaNoStep_onlyTheSummary() {
        assertThat(PortalAssistantService.handoffText(listing(), null, null))
                .isEqualTo(
                        "Le visiteur demande à être recontacté après une conversation avec"
                                + " l'assistant du portail (automatique, sans IA), au sujet de"
                                + " l'annonce « Appartement 3 pièces, Malabata ».");
    }
}
