package com.example.backend.assistant;

import com.example.backend.ai.KnownNames;
import com.example.backend.ai.NameMask;
import com.example.backend.assistant.AssistantSettings.SuggestionMode;
import com.example.backend.util.CurrentUser;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

/**
 * Suggestion au Tab de la saisie d'Atlas IA. Réglée par l'administrateur pour l'agence :
 *
 * <ul>
 *   <li>{@code SANS_IA} (par défaut) : la suite vient des questions passées de la personne, des
 *       compétences actives, de quelques tournures courantes et des noms de clients qu'elle peut
 *       lire. Instantanée, gratuite.
 *   <li>{@code CLAUDE} : le modèle propose la suite à partir du seul texte tapé et de la page
 *       ouverte (aucune donnée d'agence ne lui est donnée) ; au plus un appel toutes les 1,5 s par
 *       personne, et la suggestion sans IA quand le modèle ne répond pas. Ces appels ne comptent
 *       pas dans les messages du mois.
 *   <li>{@code COUPEE} : rien.
 * </ul>
 */
@Component
public class AssistantSuggest {

    static final int MIN_LENGTH = 3;
    static final long MODEL_INTERVAL_MS = 1500;

    /** Tournures courantes ; un nom de client peut suivre la dernière. */
    static final List<String> PHRASES =
            List.of(
                    "Résume le dossier de ",
                    "Prépare une relance WhatsApp pour ",
                    "Planifie une visite avec ",
                    "Quels biens correspondent à ",
                    "Quels clients dois-je relancer cette semaine ?",
                    "Qu’ai-je à l’agenda demain ?",
                    "Crée une tâche pour rappeler ");

    /** Après ces mots, le texte tapé est le début d'un nom de client. */
    private static final Pattern NAME_AFTER =
            Pattern.compile(
                    "(?:\\b(?:de|du|pour|avec|à|a|client|cliente|dossier)\\s+|@)([\\p{L}][\\p{L}' -]{1,40})$",
                    Pattern.CASE_INSENSITIVE);

    public record Suggestion(String completion, String source) {}

    private final AssistantSettings settings;
    private final AssistantMessageRepository messages;
    private final AssistantWorkQueries work;
    private final AssistantBrainClient brain;
    private final KnownNames knownNames;
    private final Map<String, Long> lastModelCall = new ConcurrentHashMap<>();

    public AssistantSuggest(
            AssistantSettings settings,
            AssistantMessageRepository messages,
            AssistantWorkQueries work,
            AssistantBrainClient brain,
            KnownNames knownNames) {
        this.settings = settings;
        this.messages = messages;
        this.work = work;
        this.brain = brain;
        this.knownNames = knownNames;
    }

    public Suggestion suggest(String text, String pageLabel) {
        return suggest(text, pageLabel, NameMask.numbered());
    }

    /** {@code mask} : celui qui a servi à écrire le libellé de la page. */
    public Suggestion suggest(String text, String pageLabel, NameMask mask) {
        SuggestionMode mode = settings.suggestionMode();
        if (mode == SuggestionMode.COUPEE || text == null || text.strip().length() < MIN_LENGTH) {
            return new Suggestion(null, mode.name());
        }
        String user = CurrentUser.id().orElse("");
        if (mode == SuggestionMode.CLAUDE && mayCallModel(user)) {
            knownNames.addTo(mask, List.of(text));
            Optional<String> fromModel =
                    brain.complete(mask.mask(text), pageLabel == null ? "" : pageLabel)
                            .map(mask::unmask)
                            .filter(c -> !c.isBlank());
            if (fromModel.isPresent()) {
                return new Suggestion(fromModel.get(), SuggestionMode.CLAUDE.name());
            }
        }
        return new Suggestion(local(text, user).orElse(null), SuggestionMode.SANS_IA.name());
    }

    Optional<String> local(String text, String user) {
        String typed = fold(text);
        Set<String> candidates = new LinkedHashSet<>();
        messages.recentQuestions(user, PageRequest.of(0, 100)).forEach(candidates::add);
        settings.skills().stream()
                .filter(AssistantSettings.SkillView::enabled)
                .map(AssistantSettings.SkillView::prompt)
                .forEach(candidates::add);
        candidates.addAll(PHRASES);
        for (String c : candidates) {
            if (c.length() > text.length() && fold(c).startsWith(typed)) {
                return Optional.of(c.substring(text.length()));
            }
        }
        // Début d'un nom de client après « de », « pour », « avec »…
        // « dossier de Kar » : on essaie « de Kar », puis « Kar » (chaque mot déclencheur).
        Matcher m = NAME_AFTER.matcher(text);
        int from = 0;
        while (from < text.length() && m.find(from)) {
            String start = m.group(1);
            List<String> names =
                    work.namesStartingWith(
                            start.toLowerCase(Locale.ROOT) + "%", PageRequest.of(0, 5));
            for (String n : names) {
                if (n.length() > start.length() && fold(n).startsWith(fold(start))) {
                    return Optional.of(n.substring(start.length()));
                }
            }
            from = m.start(1);
        }
        return Optional.empty();
    }

    private boolean mayCallModel(String user) {
        long now = System.currentTimeMillis();
        Long last = lastModelCall.get(user);
        if (last != null && now - last < MODEL_INTERVAL_MS) {
            return false;
        }
        lastModelCall.put(user, now);
        if (lastModelCall.size() > 5000) {
            lastModelCall.clear();
        }
        return true;
    }

    /** Minuscules sans accents, lettre par lettre : la longueur reste celle du texte. */
    static String fold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            String one = Normalizer.normalize(String.valueOf(s.charAt(i)), Normalizer.Form.NFD);
            char c = one.isEmpty() ? s.charAt(i) : one.charAt(0);
            if (c == '’') {
                c = '\'';
            }
            b.append(Character.toLowerCase(c));
        }
        return b.toString();
    }

    static List<String> phrases() {
        return new ArrayList<>(PHRASES);
    }
}
