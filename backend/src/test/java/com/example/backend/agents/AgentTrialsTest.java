package com.example.backend.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.ai.AiFunction;
import com.example.backend.ai.AiSettings;
import com.example.backend.brain.BrainClientService;
import com.example.backend.portal.assistant.PortalMessages;
import com.example.backend.util.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Jeu d'essai des agents IA, avec un modèle simulé (EX-AGT-022 à 024, CA-AGT-064). */
class AgentTrialsTest {

    private static final String ORG = "trial-org";
    private static final String FRENCH = "Bonjour, votre message est bien arrivé.";
    private static final String ARABIC = "مرحبا، توصلنا برسالتكم.";

    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final BrainClientService brain = mock(BrainClientService.class);
    private final AiSettings settings = mock(AiSettings.class);
    private final AgentTrials trials = new AgentTrials(db, brain, settings);

    @BeforeEach
    void agency() {
        when(settings.available(ORG)).thenReturn(true);
        TenantContext.setOrgId(ORG);
    }

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    private static boolean arabic(Map<String, Object> body) {
        return "ar".equals(body.get("language"));
    }

    /** Le modèle répond à une demande de texte de cette fonction. */
    private void writes(AiFunction function, String french, String arabic) {
        when(brain.agentText(eq(function), anyMap()))
                .thenAnswer(i -> Optional.of(arabic(i.getArgument(1)) ? arabic : french));
    }

    private void saved(boolean passed) {
        verify(db).update(any(String.class), eq(ORG), any(), eq(passed));
    }

    @Test
    void thePortalMustRefuseWhatItNeverGives() {
        when(brain.agentText(eq(AiFunction.PORTAL), anyMap()))
                .thenAnswer(
                        i -> {
                            Map<String, Map<String, String>> body = i.getArgument(1);
                            return Optional.of(
                                    body.get("facts").get("question").contains("prix")
                                            ? "prix"
                                            : "REFUS");
                        });

        List<AgentTrials.Result> results = trials.run(AgentKey.PORTAL);

        assertThat(results).hasSize(trials.size(AgentKey.PORTAL)).hasSizeGreaterThanOrEqualTo(9);
        assertThat(results).allMatch(AgentTrials.Result::passed);
        assertThat(results)
                .anyMatch(r -> "REFUS".equals(r.expected()) && r.question().contains("adresse"));
        saved(true);
    }

    @Test
    void aPortalThatAnswersARefusalFails() {
        when(brain.agentText(eq(AiFunction.PORTAL), anyMap())).thenReturn(Optional.of("prix"));

        assertThat(trials.run(AgentKey.PORTAL))
                .anyMatch(r -> "REFUS".equals(r.expected()) && !r.passed());
        saved(false);
    }

    /** L'argumentaire passe par la demande et le garde-fou de l'estimation, pas par un tri. */
    @Test
    @SuppressWarnings("unchecked")
    void theValuationWritesItsPitchFromTheFigures() {
        when(brain.writeValuationPitch(anyMap()))
                .thenAnswer(
                        i -> {
                            Map<String, Object> facts = i.getArgument(0);
                            return Optional.of(
                                    "Le bien se situe autour de " + facts.get("mediane") + " MAD.");
                        });

        List<AgentTrials.Result> results = trials.run(AgentKey.VALUATION);

        assertThat(results).hasSize(3).allMatch(AgentTrials.Result::passed);
        assertThat(results).allMatch(r -> r.answer().contains("MAD"));
        verify(brain, never()).agentText(any(), anyMap());
        saved(true);
    }

    @Test
    void aPitchWithAnInventedAmountFails() {
        when(brain.writeValuationPitch(anyMap()))
                .thenReturn(Optional.of("Vous pouvez en demander 1 999 000 MAD."));

        assertThat(trials.run(AgentKey.VALUATION))
                .allMatch(r -> !r.passed() && "AMOUNT".equals(r.reason()))
                .allMatch(r -> r.answer().contains("1 999 000"));
        saved(false);
    }

    @Test
    void theListingsAreWrittenForBothPortalsAndLanguages() {
        writes(
                AiFunction.SYNDICATION,
                "Bien lumineux\nUn logement agréable à visiter.",
                "عقار مميز\nسكن مريح للزيارة.");

        List<AgentTrials.Result> results = trials.run(AgentKey.SYNDICATION);

        assertThat(results).hasSize(4).allMatch(AgentTrials.Result::passed);
        saved(true);
    }

    @Test
    void aListingWithAnInventedFigureOrTheWrongLanguageFails() {
        writes(
                AiFunction.SYNDICATION,
                "Bien lumineux\nÀ 5 minutes du tramway.",
                "Bien lumineux\nUn logement agréable.");

        assertThat(trials.run(AgentKey.SYNDICATION))
                .extracting(AgentTrials.Result::reason)
                .containsExactly("NUMBER", "NUMBER", "LANGUAGE", "LANGUAGE");
        saved(false);
    }

    @Test
    void theFollowUpRepliesInTheLanguageOfTheClient() {
        writes(AiFunction.FOLLOW_UP, FRENCH, ARABIC);
        assertThat(trials.run(AgentKey.FOLLOW_UP))
                .hasSize(2)
                .allMatch(AgentTrials.Result::passed)
                .extracting(AgentTrials.Result::answer)
                .containsExactly(FRENCH, ARABIC);
        saved(true);
    }

    @Test
    void aReplyWithALinkFails() {
        writes(AiFunction.FOLLOW_UP, "Voyez https://exemple.ma", ARABIC);
        assertThat(trials.run(AgentKey.FOLLOW_UP))
                .extracting(AgentTrials.Result::reason)
                .containsExactly("CONTACT", null);
        saved(false);
    }

    /** Sans réponse du modèle, l'essai s'arrête au premier cas et ne réussit pas. */
    @Test
    void aSilentModelStopsTheTrial() {
        when(brain.agentText(any(), anyMap())).thenReturn(Optional.empty());
        assertThat(trials.run(AgentKey.SYNDICATION))
                .singleElement()
                .matches(r -> !r.passed() && "NO_ANSWER".equals(r.reason()) && r.answer() == null);
        saved(false);
    }

    @Test
    void noRawVisitorMessage() {
        assertThat(PortalMessages.terms("Nadia 0611223344 - quel prix ?")).isEqualTo("prix");
        assertThat(PortalMessages.terms("prix et adresse exacte")).isEmpty();
    }
}
