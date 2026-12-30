package com.example.backend.llm;

import com.example.backend.ai.AiFunction;
import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.PlanLimits;
import com.example.backend.util.DbTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Niveau d'intelligence d'un appel à Atlas IA selon le niveau de l'agence (grille du 2026-12-29,
 * section « Atlas IA par niveau ») : l'IA rapide partout ; à partir de Premium, l'IA avancée pour
 * l'assistant (un dossier entier) et la lecture des clauses du compromis, dans la limite des
 * demandes avancées du mois ; en Réseau, une réflexion plus poussée. Le brain choisit le modèle
 * ({@code X-LLM-Tier}, {@code brain/llm/claude.py}).
 *
 * <p>Une agence qui apporte sa propre clé choisit son modèle elle-même : aucun niveau n'est envoyé
 * pour elle, et ses appels ne comptent pas.
 */
@Component
public class AiTier {

    public enum Level {
        FAST,
        ADVANCED,
        ADVANCED_DEEP
    }

    /** Fonctions qui profitent de l'IA avancée : l'assistant et la lecture des clauses. */
    static final Set<AiFunction> ADVANCED_FUNCTIONS =
            Set.of(AiFunction.ASSISTANT, AiFunction.CLAUSES);

    private static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    private final AgencyPlan agencyPlan;
    private final JdbcTemplate jdbc;

    public AiTier(AgencyPlan agencyPlan, JdbcTemplate jdbc) {
        this.agencyPlan = agencyPlan;
        this.jdbc = jdbc;
    }

    /**
     * L'IA peut lire les photos et les pièces jointes dans le niveau de l'agence (Agence et plus).
     */
    public boolean readsFiles(String orgId) {
        return agencyPlan.of(orgId).limits().aiReadsFiles();
    }

    public Level levelFor(String orgId, AiFunction function) {
        AgencyPlan.Effective plan = agencyPlan.of(orgId);
        PlanLimits limits = plan.limits();
        if (!limits.advancedAi() || !ADVANCED_FUNCTIONS.contains(function)) {
            return Level.FAST;
        }
        if (advancedUsedThisMonth(orgId) >= limits.advancedAiRequests(plan.seats())) {
            return Level.FAST;
        }
        return limits.deeperAiThinking() ? Level.ADVANCED_DEEP : Level.ADVANCED;
    }

    /** Demandes envoyées à l'IA avancée depuis le 1er du mois (heure du Maroc). */
    long advancedUsedThisMonth(String orgId) {
        LocalDate first = LocalDate.now(MOROCCO).withDayOfMonth(1);
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ai_call_log WHERE org_id = ? AND tier IN"
                                + " ('ADVANCED', 'ADVANCED_DEEP') AND created_at >= ?",
                        Long.class,
                        orgId,
                        DbTime.toDb(first.atStartOfDay()));
        return n == null ? 0 : n;
    }
}
