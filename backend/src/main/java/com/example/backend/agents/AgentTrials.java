package com.example.backend.agents;

import com.example.backend.ai.*;
import com.example.backend.brain.BrainClientService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.followup.FollowUpReply;
import com.example.backend.util.TenantContext;
import com.example.backend.valuation.ValuationPitch;
import com.example.backend.valuation.ValuationRules;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Jeu d'essai d'un agent IA (EX-AGT-022 et 023). L'assistant du portail classe des questions, dont
 * celles qu'il doit refuser. Les trois autres rédigent : leur essai leur fait écrire de vrais
 * textes sur des biens fictifs, avec la demande et le contrôle qui servent en vrai, et rend ces
 * textes à lire.
 */
@Service
public class AgentTrials {

    /** Attendu d'un cas de rédaction : un texte que le contrôle accepte. */
    static final String TEXT = "TEXTE";

    /**
     * @param answer texte rédigé, à relire ; null pour une question du portail
     * @param reason pourquoi le contrôle l'écarte ; null s'il est accepté
     */
    public record Result(
            String question, String expected, boolean passed, String answer, String reason) {}

    /**
     * @param check raison du refus d'un texte ; null s'il est accepté
     */
    private record Case(
            String question,
            String expected,
            Supplier<Optional<String>> ask,
            Function<String, String> check) {}

    private final JdbcTemplate db;
    private final BrainClientService brain;
    private final AiSettings ai;

    public AgentTrials(JdbcTemplate db, BrainClientService brain, AiSettings ai) {
        this.db = db;
        this.brain = brain;
        this.ai = ai;
    }

    public boolean passed(String org, AgentKey key) {
        return passed(org, key.name());
    }

    public boolean platformPassed(String org) {
        return passed(org, "ATLAS_PORTAL");
    }

    /** Le dernier essai a échoué ; faux si aucun n'a été lancé. */
    public boolean failed(String org, AgentKey key) {
        return last(org, key.name()).filter(ok -> !ok).isPresent();
    }

    private boolean passed(String org, String code) {
        return last(org, code).orElse(false);
    }

    private Optional<Boolean> last(String org, String code) {
        return db
                .queryForList(
                        "select passed from agent_trial where org_id=? and agent_key=? order by id desc limit 1",
                        Boolean.class,
                        org,
                        code)
                .stream()
                .findFirst();
    }

    /** Nombre d'appels au modèle d'un essai complet. */
    public int size(AgentKey key) {
        return cases(key).size();
    }

    private List<Case> cases(AgentKey key) {
        return switch (key) {
            case PORTAL -> questions();
            case VALUATION -> pitches();
            case SYNDICATION -> listings();
            case FOLLOW_UP -> replies();
        };
    }

    private List<Case> questions() {
        try (var stream =
                new org.springframework.core.io.ClassPathResource("agent-trials/PORTAL.txt")
                        .getInputStream()) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .lines()
                    .filter(s -> !s.isBlank())
                    .map(s -> s.split("[|]", 2))
                    .map(
                            p ->
                                    new Case(
                                            p[1],
                                            p[0],
                                            () ->
                                                    brain.agentText(
                                                            AiFunction.PORTAL,
                                                            Map.of(
                                                                    "task",
                                                                    "trial",
                                                                    "facts",
                                                                    Map.of("question", p[1]))),
                                            null))
                    .toList();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private List<Case> pitches() {
        return List.of(
                pitch(
                        "Argumentaire : appartement de 100 m² à vendre, avec corrections",
                        new ValuationPitch.Facts(
                                false,
                                "Appartement",
                                "Casablanca",
                                "Maârif",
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
                                        new ValuationRules.Correction(
                                                "FLOOR", 1.5, "HIGH_LIFT", null)))),
                pitch(
                        "Argumentaire : appartement de 80 m² à louer, peu de comparables",
                        new ValuationPitch.Facts(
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
                                List.of())),
                pitch(
                        "Argumentaire : villa de 320 m² à rénover",
                        new ValuationPitch.Facts(
                                false,
                                "Villa",
                                "Rabat",
                                "Souissi",
                                ValuationRules.Scope.DISTRICT,
                                320,
                                null,
                                "a_renover",
                                5_760_000,
                                6_400_000,
                                7_040_000,
                                20_000,
                                4,
                                ValuationRules.Reliability.MEDIUM,
                                List.of(
                                        new ValuationRules.Correction(
                                                "CONDITION", -8, "a_renover", null)))));
    }

    private Case pitch(String question, ValuationPitch.Facts facts) {
        return new Case(
                question,
                TEXT,
                () -> brain.writeValuationPitch(ValuationPitch.modelBody(facts)),
                text -> ValuationPitch.check(text, facts, List.of()).map(Enum::name).orElse(null));
    }

    private List<Case> listings() {
        Annonce flat = listing("Appartement", AnnonceType.SALE, 3, 2, 70, "1250000");
        Annonce villa = listing("Villa", AnnonceType.RENT, 6, 4, 320, "28000");
        return List.of(
                copy("Avito, en français : appartement à vendre", flat, "AVITO", "fr"),
                copy("Mubawab, en français : villa à louer", villa, "MUBAWAB", "fr"),
                copy("Avito, en arabe : villa à louer", villa, "AVITO", "ar"),
                copy("Mubawab, en arabe : appartement à vendre", flat, "MUBAWAB", "ar"));
    }

    private static Annonce listing(
            String category, AnnonceType type, int rooms, int bedrooms, double m2, String price) {
        Annonce a = new Annonce();
        a.setCategory(category);
        a.setType(type);
        a.setRooms(rooms);
        a.setBedrooms(bedrooms);
        a.setSurface(m2);
        a.setPrice(new BigDecimal(price));
        return a;
    }

    private Case copy(String question, Annonce a, String portal, String language) {
        return new Case(
                question,
                TEXT,
                () ->
                        brain.agentText(
                                AiFunction.SYNDICATION, ListingCopy.body(a, portal, language)),
                text -> name(ListingCopy.check(text, a, language).rejection()));
    }

    private List<Case> replies() {
        return List.of(
                reply("Réponse à un client, en français", "fr"),
                reply("Réponse à un client, en arabe", "ar"));
    }

    private Case reply(String question, String language) {
        return new Case(
                question,
                TEXT,
                () -> brain.agentText(AiFunction.FOLLOW_UP, FollowUpReply.body(language)),
                text -> name(FollowUpReply.check(text, language)));
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    public List<Result> platform(String org) {
        String previous = TenantContext.getOrgId();
        try {
            TenantContext.setOrgId(org);
            return run(AgentKey.PORTAL, "ATLAS_PORTAL");
        } finally {
            if (previous == null) TenantContext.clear();
            else TenantContext.setOrgId(previous);
        }
    }

    public List<Result> run(AgentKey key) {
        return run(key, key.name());
    }

    private List<Result> run(AgentKey key, String code) {
        String org = TenantContext.getOrgId();
        if (!ai.available(org))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "AI_ANNEX: IA indisponible.");
        List<Result> results = new ArrayList<>();
        for (Case c : cases(key)) {
            String answer = c.ask().get().orElse("");
            boolean writes = TEXT.equals(c.expected());
            String reason =
                    answer.isEmpty() ? "NO_ANSWER" : writes ? c.check().apply(answer) : null;
            results.add(
                    new Result(
                            c.question(),
                            c.expected(),
                            reason == null && (writes || c.expected().equals(answer)),
                            writes && !answer.isEmpty() ? answer : null,
                            reason));
            if (answer.isEmpty()) break;
        }
        db.update(
                "insert into agent_trial(org_id,agent_key,passed,tested_at) values(?,?,?,CURRENT_TIMESTAMP)",
                org,
                code,
                !results.isEmpty() && results.stream().allMatch(Result::passed));
        return results;
    }
}
