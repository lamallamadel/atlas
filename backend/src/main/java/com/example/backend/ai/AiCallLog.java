package com.example.backend.ai;

import com.example.backend.util.CurrentUser;
import com.example.backend.util.DbTime;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Journal des appels à un modèle (SF-27, A6) : qui, quelle fonction, quel fournisseur, combien de
 * jetons, et le nom des champs envoyés. Jamais leur contenu, ni la réponse, ni une clé.
 */
@Component
public class AiCallLog {

    private static final Logger log = LoggerFactory.getLogger(AiCallLog.class);

    public record Usage(
            String orgId,
            String function,
            String provider,
            long calls,
            long failures,
            long tokensIn,
            long tokensOut,
            long averageMs) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper json = new ObjectMapper();

    public AiCallLog(JdbcTemplate jdbc, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Écrit la mesure renvoyée par le brain ; un échec d'écriture ne gêne jamais la fonction. */
    /**
     * @param tier niveau d'IA demandé au brain ({@code AiTier.Level}), null avec la clé de l'agence
     */
    public void record(String orgId, String function, String fields, String tier, String usage) {
        if (orgId == null || function == null) {
            return;
        }
        try {
            JsonNode u = json.readTree(usage);
            int calls = u.path("calls").asInt(0);
            if (calls == 0) {
                return;
            }
            tx.executeWithoutResult(
                    s ->
                            jdbc.update(
                                    "INSERT INTO ai_call_log (org_id, user_id, function_code,"
                                            + " provider, model, tokens_in, tokens_out,"
                                            + " duration_ms, calls, succeeded, fields, tier,"
                                            + " created_at)"
                                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                                    orgId,
                                    CurrentUser.id().orElse(null),
                                    function,
                                    cut(u.path("provider").asText("inconnu"), 32),
                                    cut(u.path("model").asText(null), 120),
                                    u.path("in").asLong(0),
                                    u.path("out").asLong(0),
                                    u.path("ms").asLong(0),
                                    calls,
                                    u.path("ok").asBoolean(false),
                                    cut(fields, 500),
                                    cut(tier, 16),
                                    DbTime.toDb(LocalDateTime.now())));
        } catch (Exception e) {
            log.warn("Appel d'IA non journalisé ({})", e.getClass().getSimpleName());
        }
    }

    /** Usage par agence et par fonction depuis {@code days} jours, les plus gros d'abord. */
    public List<Usage> usage(int days) {
        return jdbc.query(
                "SELECT org_id, function_code, provider, SUM(calls) AS n,"
                        + " SUM(CASE WHEN succeeded THEN 0 ELSE 1 END) AS failed,"
                        + " SUM(tokens_in) AS t_in, SUM(tokens_out) AS t_out,"
                        + " AVG(duration_ms) AS ms FROM ai_call_log WHERE created_at >= ?"
                        + " GROUP BY org_id, function_code, provider"
                        + " ORDER BY SUM(tokens_in + tokens_out) DESC, org_id, function_code"
                        + " LIMIT 500",
                (rs, i) ->
                        new Usage(
                                rs.getString("org_id"),
                                rs.getString("function_code"),
                                rs.getString("provider"),
                                rs.getLong("n"),
                                rs.getLong("failed"),
                                rs.getLong("t_in"),
                                rs.getLong("t_out"),
                                Math.round(rs.getDouble("ms"))),
                DbTime.toDb(LocalDateTime.now().minusDays(days)));
    }

    /** Requêtes d'IA d'une agence sur une période, toutes fonctions confondues. */
    public record Requests(long calls, long failures) {}

    /**
     * Requêtes d'IA par agence depuis {@code days} jours : l'unité des forfaits, lue par l'équipe
     * Atlas dans la table des volumes (SF-33, EX-AGT-112). Jamais le contenu.
     */
    public Map<String, Requests> requestsByOrg(int days) {
        Map<String, Requests> byOrg = new HashMap<>();
        jdbc.query(
                "SELECT org_id, SUM(calls) AS n,"
                        + " SUM(CASE WHEN succeeded THEN 0 ELSE 1 END) AS failed"
                        + " FROM ai_call_log WHERE created_at >= ? GROUP BY org_id",
                rs -> {
                    byOrg.put(
                            rs.getString("org_id"),
                            new Requests(rs.getLong("n"), rs.getLong("failed")));
                },
                DbTime.toDb(LocalDateTime.now().minusDays(days)));
        return byOrg;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
