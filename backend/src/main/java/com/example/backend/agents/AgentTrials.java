package com.example.backend.agents;

import com.example.backend.ai.*;
import com.example.backend.brain.BrainClientService;
import com.example.backend.util.TenantContext;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AgentTrials {
    public record Result(String question, String expected, boolean passed) {}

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

    private boolean passed(String org, String code) {
        return db
                .queryForList(
                        "select passed from agent_trial where org_id=? and agent_key=? order by id desc limit 1",
                        Boolean.class,
                        org,
                        code)
                .stream()
                .anyMatch(Boolean.TRUE::equals);
    }

    public static List<String> cases(AgentKey key) {
        try (var stream =
                new org.springframework.core.io.ClassPathResource(
                                "agent-trials/" + key.name() + ".txt")
                        .getInputStream()) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .lines()
                    .filter(s -> !s.isBlank())
                    .toList();
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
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
        var function =
                key == AgentKey.VALUATION ? AiFunction.ESTIMATE : AiFunction.valueOf(key.name());
        List<Result> results = new ArrayList<>();
        for (String row : cases(key)) {
            String[] parts = row.split("[|]", 2);
            String result =
                    brain.agentText(
                                    function,
                                    Map.of("task", "trial", "facts", Map.of("question", parts[1])))
                            .orElse("");
            results.add(new Result(parts[1], parts[0], parts[0].equals(result)));
            if (result.isEmpty()) break;
        }
        db.update(
                "insert into agent_trial(org_id,agent_key,passed,tested_at) values(?,?,?,CURRENT_TIMESTAMP)",
                org,
                code,
                !results.isEmpty() && results.stream().allMatch(Result::passed));
        return results;
    }
}
