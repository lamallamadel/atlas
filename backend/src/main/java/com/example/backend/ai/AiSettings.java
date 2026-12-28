package com.example.backend.ai;

import com.example.backend.entity.OrganizationSettings;
import com.example.backend.llm.LlmProviderConfig;
import com.example.backend.llm.LlmProviderConfigRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Accord et réglages d'IA d'une agence (SF-27, A8 et A12), dans {@code organization_settings.ai}.
 * L'IA générative est coupée tant que l'administrateur n'a pas accepté l'annexe IA et allumé. Relu
 * dans la base à chaque appel, sans cache : couper vaut tout de suite.
 */
@Service
public class AiSettings {

    static final String SECTION = "ai";

    public enum Region {
        STANDARD,
        /** Fournisseur traité en Europe, réglé par Atlas ; jamais remplacé par un autre. */
        EUROPE
    }

    public record Annex(String version, String acceptedAt, String acceptedBy) {}

    /** État lu ; {@code off} : champs que l'IA ne lit pas. */
    public record State(
            boolean generative, Region region, boolean files, Set<AiField> off, Annex annex) {

        static final State OFF =
                new State(false, Region.STANDARD, false, EnumSet.noneOf(AiField.class), null);
    }

    public record FieldView(String code, String group, String label, boolean allowed) {}

    /**
     * @param available l'IA est allumée et un fournisseur de la région choisie est réglé
     * @param annexVersion version de l'annexe à accepter ; vide = texte pas encore publié
     */
    public record View(
            boolean generative,
            boolean available,
            Region region,
            boolean europeConfigured,
            boolean files,
            List<FieldView> fields,
            Annex annex,
            String annexVersion,
            boolean editable) {}

    public record Change(
            boolean generative,
            Region region,
            boolean files,
            Set<AiField> fieldsOff,
            boolean acceptAnnex) {}

    private final OrganizationSettingsRepository settings;
    private final LlmProviderConfigRepository providers;
    private final String annexVersion;

    public AiSettings(
            OrganizationSettingsRepository settings,
            LlmProviderConfigRepository providers,
            @Value("${atlas.ai.annex-version:}") String annexVersion) {
        this.settings = settings;
        this.providers = providers;
        this.annexVersion = annexVersion == null ? "" : annexVersion.trim();
    }

    public State of(String orgId) {
        if (orgId == null || orgId.isBlank()) {
            return State.OFF;
        }
        // Projection, pas l'entité : une session longue ne rend pas un ancien réglage.
        List<Map<String, Object>> rows = settings.findSettingsMap(orgId);
        Map<String, Object> all = rows.isEmpty() ? null : rows.get(0);
        if (all == null || !(all.get(SECTION) instanceof Map<?, ?> s)) {
            return State.OFF;
        }
        Set<AiField> off = EnumSet.noneOf(AiField.class);
        if (s.get("fieldsOff") instanceof List<?> l) {
            for (AiField f : AiField.values()) {
                if (l.contains(f.name())) {
                    off.add(f);
                }
            }
        }
        Annex annex =
                s.get("annex") instanceof Map<?, ?> a
                        ? new Annex(
                                text(a.get("version")),
                                text(a.get("acceptedAt")),
                                text(a.get("acceptedBy")))
                        : null;
        return new State(
                annex != null && Boolean.TRUE.equals(s.get("generative")),
                "EUROPE".equals(s.get("region")) ? Region.EUROPE : Region.STANDARD,
                Boolean.TRUE.equals(s.get("files")),
                off,
                annex);
    }

    /** L'agence a allumé l'IA et sa région a un fournisseur. */
    public boolean available(String orgId) {
        return available(orgId, of(orgId));
    }

    private boolean available(String orgId, State s) {
        return s.generative()
                && (s.region() == Region.STANDARD
                        || europeConfigured()
                        || providers.findByOrgId(orgId).isPresent());
    }

    private boolean europeConfigured() {
        return providers.findByOrgId(LlmProviderConfig.PLATFORM_EUROPE).isPresent();
    }

    public Set<AiField> fieldsOff() {
        return of(TenantContext.getOrgId()).off();
    }

    public View view() {
        String orgId = TenantContext.getOrgId();
        State s = of(orgId);
        return new View(
                s.generative(),
                available(orgId, s),
                s.region(),
                europeConfigured(),
                s.files(),
                Arrays.stream(AiField.values())
                        .map(
                                f ->
                                        new FieldView(
                                                f.name(),
                                                f.group(),
                                                f.label(),
                                                !s.off().contains(f)))
                        .toList(),
                s.annex(),
                annexVersion,
                AccessPolicy.isAdmin());
    }

    /**
     * Enregistre les réglages. Allumer demande l'accord à la version publiée de l'annexe : 409 si
     * elle ne l'est pas, 400 sans accord.
     */
    @Transactional
    public View save(Change c) {
        requireAdmin();
        Annex annex = of(TenantContext.getOrgId()).annex();
        if (c.generative() && (annex == null || !annexVersion.equals(annex.version()))) {
            if (annexVersion.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "AI_ANNEX_NOT_PUBLISHED");
            }
            if (!c.acceptAnnex()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AI_ANNEX_REQUIRED");
            }
            annex =
                    new Annex(
                            annexVersion,
                            LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                            CurrentUser.id().orElse("inconnu"));
        }
        Map<String, Object> s = new HashMap<>();
        s.put("generative", c.generative());
        s.put("region", (c.region() == null ? Region.STANDARD : c.region()).name());
        s.put("files", c.files());
        s.put(
                "fieldsOff",
                c.fieldsOff() == null
                        ? List.of()
                        : c.fieldsOff().stream().map(AiField::name).sorted().toList());
        if (annex != null) {
            s.put(
                    "annex",
                    Map.of(
                            "version", annex.version(),
                            "acceptedAt", annex.acceptedAt(),
                            "acceptedBy", annex.acceptedBy()));
        }
        write(s);
        return view();
    }

    /** Coupe l'IA sans toucher au reste ; permis même en lecture seule. */
    @Transactional
    public View switchOff() {
        requireAdmin();
        String orgId = TenantContext.getOrgId();
        settings.findByOrgId(orgId)
                .map(OrganizationSettings::getSettings)
                .map(all -> all.get(SECTION))
                .filter(Map.class::isInstance)
                .ifPresent(
                        old -> {
                            Map<String, Object> s = new HashMap<>();
                            ((Map<?, ?>) old).forEach((k, v) -> s.put(String.valueOf(k), v));
                            s.put("generative", false);
                            write(s);
                        });
        return view();
    }

    private void write(Map<String, Object> section) {
        String orgId = TenantContext.getOrgId();
        OrganizationSettings entity =
                settings.findByOrgId(orgId)
                        .orElseGet(
                                () -> {
                                    OrganizationSettings created = new OrganizationSettings();
                                    created.setOrgId(orgId);
                                    return created;
                                });
        Map<String, Object> all =
                entity.getSettings() == null
                        ? new HashMap<>()
                        : new HashMap<>(entity.getSettings());
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.saveAndFlush(entity);
    }

    private static void requireAdmin() {
        if (!AccessPolicy.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
    }

    private static String text(Object v) {
        return v == null ? "" : v.toString();
    }
}
