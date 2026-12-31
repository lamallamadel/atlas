package com.example.backend.assistant;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.llm.LlmProviderResolver;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.DbTime;
import com.example.backend.util.TenantContext;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réglages d'Atlas IA pour l'agence : compétences activées (section {@code assistant.skills} de
 * {@code organization_settings}, toutes actives sans réglage) et messages du mois.
 *
 * <p>Le plafond de messages par mois est le quota du niveau de l'agence, par utilisateur payé
 * ({@link com.example.backend.billing.PlanLimits}) ; la configuration peut le remplacer par formule
 * ({@code atlas.assistant.monthly-messages.<FORMULE>}, {@code .trial} pour l'essai et l'accès
 * offert ; 0 = sans limite).
 */
@Component
public class AssistantSettings {

    static final String SECTION = "assistant";
    static final String SKILLS = "skills";
    static final String SUGGESTIONS = "suggestions";

    /** Suggestion au Tab : sans IA (par défaut), rédigée par Claude, ou coupée. */
    public enum SuggestionMode {
        SANS_IA,
        CLAUDE,
        COUPEE
    }

    public record AgencySettings(SuggestionMode suggestions, boolean editable) {}

    private static final ZoneId MOROCCO = ZoneId.of("Africa/Casablanca");

    public record SkillView(
            String code,
            String label,
            String description,
            String prompt,
            String icon,
            boolean enabled,
            boolean managersOnly) {}

    /** Messages envoyés ce mois par l'agence ; {@code limit} null = sans limite. */
    public record Usage(long used, Integer limit) {}

    private final OrganizationSettingsRepository settings;
    private final AgencyPlan agencyPlan;
    private final JdbcTemplate jdbc;
    private final Environment env;
    private final TransactionTemplate tx;
    private final LlmProviderResolver llmProviders;

    public AssistantSettings(
            OrganizationSettingsRepository settings,
            AgencyPlan agencyPlan,
            JdbcTemplate jdbc,
            Environment env,
            TransactionTemplate tx,
            LlmProviderResolver llmProviders) {
        this.settings = settings;
        this.agencyPlan = agencyPlan;
        this.jdbc = jdbc;
        this.env = env;
        this.tx = tx;
        this.llmProviders = llmProviders;
    }

    // ------------------------------------------------------------------ compétences

    /** Compétences que l'utilisateur peut voir (les chiffres de l'agence : managers). */
    public List<SkillView> skills() {
        Set<AssistantSkill> off = disabled(TenantContext.getOrgId());
        boolean manager = AccessPolicy.isManagerOrAdmin();
        return Arrays.stream(AssistantSkill.values())
                .filter(s -> manager || !s.managersOnly())
                .map(s -> view(s, !off.contains(s)))
                .toList();
    }

    public boolean enabled(AssistantSkill skill) {
        return !disabled(TenantContext.getOrgId()).contains(skill);
    }

    /** Outils coupés parce que leur compétence l'est. */
    public Set<String> disabledTools() {
        return disabled(TenantContext.getOrgId()).stream()
                .map(AssistantSkill::tool)
                .filter(t -> t != null)
                .collect(Collectors.toSet());
    }

    /** Active ou coupe une compétence pour toute l'agence : administrateur seulement. */
    public SkillView setEnabled(String code, boolean enabled) {
        if (!AccessPolicy.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
        AssistantSkill skill;
        try {
            skill = AssistantSkill.valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "SKILL_NOT_FOUND");
        }
        String orgId = TenantContext.getOrgId();
        tx.executeWithoutResult(
                s -> {
                    OrganizationSettings entity =
                            settings.findByOrgId(orgId)
                                    .orElseGet(
                                            () -> {
                                                OrganizationSettings created =
                                                        new OrganizationSettings();
                                                created.setOrgId(orgId);
                                                return created;
                                            });
                    Map<String, Object> all =
                            entity.getSettings() == null
                                    ? new HashMap<>()
                                    : new HashMap<>(entity.getSettings());
                    Map<String, Object> section = new HashMap<>();
                    if (all.get(SECTION) instanceof Map<?, ?> existing) {
                        existing.forEach((k, v) -> section.put(String.valueOf(k), v));
                    }
                    Map<String, Object> skills = new HashMap<>();
                    if (section.get(SKILLS) instanceof Map<?, ?> existing) {
                        existing.forEach((k, v) -> skills.put(String.valueOf(k), v));
                    }
                    skills.put(skill.name(), enabled);
                    section.put(SKILLS, skills);
                    all.put(SECTION, section);
                    entity.setSettings(all);
                    settings.save(entity);
                });
        return view(skill, enabled);
    }

    public AgencySettings agencySettings() {
        return new AgencySettings(suggestionMode(), AccessPolicy.isAdmin());
    }

    public SuggestionMode suggestionMode() {
        Object v = section(TenantContext.getOrgId()).get(SUGGESTIONS);
        try {
            return v == null ? SuggestionMode.SANS_IA : SuggestionMode.valueOf(v.toString());
        } catch (IllegalArgumentException e) {
            return SuggestionMode.SANS_IA;
        }
    }

    /** Règle la suggestion au Tab pour toute l'agence : administrateur seulement. */
    public AgencySettings setSuggestionMode(SuggestionMode mode) {
        if (!AccessPolicy.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
        updateSection(section -> section.put(SUGGESTIONS, mode.name()));
        return agencySettings();
    }

    private Map<String, Object> section(String orgId) {
        if (orgId == null) {
            return Map.of();
        }
        return settings.findByOrgId(orgId)
                .map(OrganizationSettings::getSettings)
                .map(all -> all.get(SECTION))
                .filter(Map.class::isInstance)
                .map(
                        m -> {
                            Map<String, Object> out = new HashMap<>();
                            ((Map<?, ?>) m).forEach((k, v) -> out.put(String.valueOf(k), v));
                            return out;
                        })
                .orElse(Map.of());
    }

    private void updateSection(java.util.function.Consumer<Map<String, Object>> change) {
        String orgId = TenantContext.getOrgId();
        tx.executeWithoutResult(
                s -> {
                    OrganizationSettings entity =
                            settings.findByOrgId(orgId)
                                    .orElseGet(
                                            () -> {
                                                OrganizationSettings created =
                                                        new OrganizationSettings();
                                                created.setOrgId(orgId);
                                                return created;
                                            });
                    Map<String, Object> all =
                            entity.getSettings() == null
                                    ? new HashMap<>()
                                    : new HashMap<>(entity.getSettings());
                    Map<String, Object> section = new HashMap<>();
                    if (all.get(SECTION) instanceof Map<?, ?> existing) {
                        existing.forEach((k, v) -> section.put(String.valueOf(k), v));
                    }
                    change.accept(section);
                    all.put(SECTION, section);
                    entity.setSettings(all);
                    settings.save(entity);
                });
    }

    private Set<AssistantSkill> disabled(String orgId) {
        if (orgId == null) {
            return Set.of();
        }
        return settings.findByOrgId(orgId)
                .map(OrganizationSettings::getSettings)
                .map(all -> all.get(SECTION))
                .filter(Map.class::isInstance)
                .map(section -> ((Map<?, ?>) section).get(SKILLS))
                .filter(Map.class::isInstance)
                .map(
                        m ->
                                Arrays.stream(AssistantSkill.values())
                                        .filter(
                                                s ->
                                                        Boolean.FALSE.equals(
                                                                ((Map<?, ?>) m).get(s.name())))
                                        .collect(Collectors.toSet()))
                .orElse(Set.of());
    }

    private static SkillView view(AssistantSkill s, boolean enabled) {
        return new SkillView(
                s.name(),
                s.label(),
                s.description(),
                s.prompt(),
                s.icon(),
                enabled,
                s.managersOnly());
    }

    // ------------------------------------------------------------------ messages du mois

    public Usage usage() {
        return usage(TenantContext.getOrgId());
    }

    /** Requêtes d'IA du mois d'une agence donnée (écran Agents IA, SF-33). */
    public Usage usage(String orgId) {
        return new Usage(used(orgId), ownKey(orgId) ? null : limit(orgId));
    }

    /** 429 {@code ASSISTANT_QUOTA_REACHED} quand l'agence a atteint son plafond du mois. */
    public void requireQuota() {
        String orgId = TenantContext.getOrgId();
        // Une agence qui apporte sa propre clé paie sa consommation : pas de plafond d'Atlas
        // (SF-29).
        if (ownKey(orgId)) {
            return;
        }
        Integer limit = limit(orgId);
        if (limit != null && used(orgId) >= limit) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS, "ASSISTANT_QUOTA_REACHED");
        }
    }

    private boolean ownKey(String orgId) {
        return llmProviders.resolve(orgId).map(s -> s.ownedByAgency()).orElse(false);
    }

    private long used(String orgId) {
        LocalDate first = LocalDate.now(MOROCCO).withDayOfMonth(1);
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM assistant_message WHERE org_id = ? AND role = 'USER'"
                                + " AND created_at >= ?",
                        Long.class,
                        orgId,
                        DbTime.toDb(first.atStartOfDay()));
        return n == null ? 0 : n;
    }

    /**
     * Plafond du mois : la configuration si elle en donne un pour la formule ({@code 0} = sans
     * limite), sinon le quota du niveau multiplié par les utilisateurs payés (grille du 2026-12-29
     * : 100, 500, 1 500 ou 3 000 demandes par utilisateur).
     */
    private Integer limit(String orgId) {
        AgencyPlan.Effective plan = agencyPlan.fresh(orgId);
        String key = plan.paid() ? plan.plan().name() : "trial";
        Integer v = env.getProperty("atlas.assistant.monthly-messages." + key, Integer.class);
        if (v != null) {
            return v <= 0 ? null : v;
        }
        return plan.limits().aiRequests(plan.seats());
    }
}
