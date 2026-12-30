package com.example.backend.portal.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.backend.portal.assistant.PortalAssistantService.Criteria;
import com.example.backend.portal.assistant.PortalAssistantService.Line;
import com.example.backend.portal.assistant.PortalAssistantService.Speaker;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Texte de passage de main lu par l'agent dans le dossier. */
class PortalAssistantServiceTest {

    @Test
    void criteriaAndConversationAreWrittenForTheAgent() {
        String text =
                PortalAssistantService.handoffText(
                        new Criteria("RENT", "Rabat", null, 8000L, null),
                        List.of(
                                new Line(Speaker.ASSISTANT, "Bonjour."),
                                new Line(Speaker.VISITOR, "  Animaux   acceptés ?  ")));

        assertThat(text)
                .isEqualTo(
                        "Conversation avec l'assistant du portail (version sans IA).\n"
                                + "Recherche : location, Rabat, budget jusqu'à 8000 MAD.\n\n"
                                + "Assistant : Bonjour.\n"
                                + "Visiteur : Animaux acceptés ?");
    }

    @Test
    void aLongConversationKeepsItsLastExchangesWithinTheMessageLimit() {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            lines.add(new Line(Speaker.VISITOR, i + " " + "a".repeat(590)));
        }
        String text = PortalAssistantService.handoffText(null, lines);

        assertThat(text.length()).isLessThanOrEqualTo(PortalAssistantService.MESSAGE_MAX);
        assertThat(text).contains("…\n").contains("Visiteur : 39 ").doesNotContain("Visiteur : 0 ");
    }

    @Test
    void noCriteriaNoConversation_onlyTheHeader() {
        assertThat(PortalAssistantService.handoffText(null, null))
                .isEqualTo("Conversation avec l'assistant du portail (version sans IA).");
    }
}
