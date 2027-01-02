package com.example.backend.entitlement;

import com.example.backend.billing.AgencyPlan;
import com.example.backend.billing.Plan;
import com.example.backend.billing.PlanFeatures;
import com.example.backend.entity.FeatureFlagEntity;
import com.example.backend.repository.FeatureFlagRepository;
import com.example.backend.util.TenantContext;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Modules d'une agence ({@code Entitlements.check} de la spec). Sans ligne dans {@code
 * feature_flag}, un module est actif, sauf s'il figure dans {@code atlas.features.off-by-default}
 * (décision du 14/12/2026 : Coop habitat et API publique masqués au lancement) ; le super-admin
 * l'active ou le désactive au cas par cas. Le socle {@code core.*} est toujours actif. Un module
 * gardé ({@link Feature#guarded()}) fait exception : sans ligne, il est fermé, même absent de la
 * liste, tant que sa clé n'est pas dans {@code atlas.features.guarded-open}.
 *
 * <p>Un module doit aussi être inclus dans le niveau de l'agence ({@link PlanFeatures}, grille du
 * 2026-12-29) : allumé mais hors de son niveau, il reste coupé, avec un message qui dit à partir de
 * quel niveau il est inclus.
 *
 * <p>Lu à chaque requête protégée : gardé en mémoire {@value #TTL_SECONDS} secondes par instance.
 */
@Service
public class EntitlementService {

    private static final Logger log = LoggerFactory.getLogger(EntitlementService.class);
    static final long TTL_SECONDS = 30;

    /** État d'un module pour une agence. */
    /**
     * @param minimumPlan niveau à partir duquel le module est inclus ; null = tous les niveaux
     * @param includedInPlan inclus dans le niveau de l'agence
     */
    public record FeatureStatus(
            String key,
            String label,
            boolean enabled,
            boolean core,
            boolean enforced,
            Plan minimumPlan,
            boolean includedInPlan) {}

    private record Cached(Map<String, Boolean> flags, Instant until) {}

    private final FeatureFlagRepository repository;
    private final Set<String> offByDefault;

    /** Modules gardés ouverts sans ligne : vide en production, rempli pour les tests. */
    private final Set<String> guardedOpen;

    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    /**
     * Null dans les tests unitaires qui ne regardent que les réglages : aucun contrôle de niveau.
     */
    private final AgencyPlan agencyPlan;

    public EntitlementService(FeatureFlagRepository repository, String offByDefault) {
        this(repository, offByDefault, null);
    }

    public EntitlementService(
            FeatureFlagRepository repository, String offByDefault, AgencyPlan agencyPlan) {
        this(repository, offByDefault, "", agencyPlan);
    }

    @Autowired
    public EntitlementService(
            FeatureFlagRepository repository,
            @Value("${atlas.features.off-by-default:}") String offByDefault,
            @Value("${atlas.features.guarded-open:}") String guardedOpen,
            AgencyPlan agencyPlan) {
        this.repository = repository;
        this.agencyPlan = agencyPlan;
        this.offByDefault = keys(offByDefault);
        this.guardedOpen = keys(guardedOpen);
    }

    /** État d'un module pour une agence qui n'a pas de ligne {@code feature_flag} à son nom. */
    public boolean enabledByDefault(Feature feature) {
        if (feature.core()) {
            return true;
        }
        if (offByDefault.contains(feature.key())) {
            return false;
        }
        // Module gardé : fermé tant que personne n'a écrit sa clé pour l'ouvrir.
        return !feature.guarded() || guardedOpen.contains(feature.key());
    }

    private static Set<String> keys(String list) {
        return Arrays.stream((list == null ? "" : list).split(","))
                .map(String::trim)
                .filter(k -> !k.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @Transactional(readOnly = true)
    public boolean isEnabled(String orgId, Feature feature) {
        if (feature.core() || orgId == null || orgId.isBlank()) {
            return true;
        }
        return switchedOn(orgId, feature) && includedInPlan(orgId, feature);
    }

    /**
     * Le module est ouvert pour l'agence, sans regarder son niveau : l'écran Agents IA montre la
     * carte d'un agent IA ouvert mais hors du niveau, avec le niveau qui l'inclut (SF-33).
     */
    @Transactional(readOnly = true)
    public boolean isSwitchedOn(String orgId, Feature feature) {
        return feature.core() || orgId == null || orgId.isBlank() || switchedOn(orgId, feature);
    }

    /** Réglage de l'agence (ou défaut), sans regarder son niveau. */
    private boolean switchedOn(String orgId, Feature feature) {
        return flags(orgId).getOrDefault(feature.key(), enabledByDefault(feature));
    }

    /** Le module est dans le niveau de l'agence. */
    public boolean includedInPlan(String orgId, Feature feature) {
        if (feature.core() || agencyPlan == null || orgId == null || orgId.isBlank()) {
            return true;
        }
        return PlanFeatures.includes(agencyPlan.of(orgId).plan(), feature);
    }

    /** Lève {@link FeatureDisabledException} si l'agence courante n'a pas ce module. */
    @Transactional(readOnly = true)
    public void require(Feature feature) {
        require(TenantContext.getOrgId(), feature);
    }

    /**
     * Comme {@link #require(Feature)}, pour une agence donnée : les appels par clé d'API portent
     * l'agence dans un attribut de requête, pas dans le contexte.
     */
    @Transactional(readOnly = true)
    public void require(String orgId, Feature feature) {
        if (feature.core() || orgId == null || orgId.isBlank()) {
            return;
        }
        if (!switchedOn(orgId, feature)) {
            throw new FeatureDisabledException(feature);
        }
        if (!includedInPlan(orgId, feature)) {
            throw FeatureDisabledException.notInPlan(
                    feature, PlanFeatures.minimum(feature).orElse(null));
        }
    }

    /** Catalogue complet avec l'état pour l'agence. */
    @Transactional(readOnly = true)
    public List<FeatureStatus> list(String orgId) {
        List<FeatureStatus> result = new ArrayList<>();
        for (Feature f : Feature.values()) {
            result.add(
                    new FeatureStatus(
                            f.key(),
                            f.label(),
                            isEnabled(orgId, f),
                            f.core(),
                            f.enforced(),
                            PlanFeatures.minimum(f).orElse(null),
                            includedInPlan(orgId, f)));
        }
        return result;
    }

    /**
     * Lignes {@code feature_flag} de l'agence, complétées par les modules du catalogue qui n'en ont
     * pas (non persistées, dans leur état par défaut) : c'est ce que voit l'écran d'administration.
     */
    @Transactional(readOnly = true)
    public List<FeatureFlagEntity> adminView(String orgId) {
        List<FeatureFlagEntity> rows = new ArrayList<>(repository.findByOrgId(orgId));
        for (Feature f : Feature.values()) {
            if (!f.core() && rows.stream().noneMatch(r -> f.key().equals(r.getFeatureKey()))) {
                rows.add(newRow(orgId, f, enabledByDefault(f)));
            }
        }
        return rows;
    }

    /**
     * Active ou désactive un module pour une agence (super-admin). Crée la ligne pour un module du
     * catalogue ; une ancienne clé hors catalogue doit déjà exister. Le socle est refusé.
     */
    @Transactional
    public FeatureFlagEntity setEnabled(String orgId, String key, boolean enabled) {
        Feature feature = Feature.fromKey(key).orElse(null);
        if (feature != null && feature.core()) {
            throw new IllegalArgumentException(
                    "CORE_FEATURE: le socle (" + key + ") ne peut pas être désactivé.");
        }
        FeatureFlagEntity row =
                repository
                        .findByOrgIdAndFeatureKey(orgId, key)
                        .orElseGet(
                                () -> {
                                    if (feature == null) {
                                        throw new IllegalArgumentException(
                                                "Feature not found: " + key);
                                    }
                                    return newRow(orgId, feature, enabled);
                                });
        row.setEnabled(enabled);
        row.setUpdatedAt(LocalDateTime.now());
        FeatureFlagEntity saved = repository.save(row);
        cache.remove(orgId);
        log.info("Feature {} {} for org {}", key, enabled ? "enabled" : "disabled", orgId);
        return saved;
    }

    private Map<String, Boolean> flags(String orgId) {
        Cached cached = cache.get(orgId);
        if (cached != null && cached.until().isAfter(Instant.now())) {
            return cached.flags();
        }
        Map<String, Boolean> flags = new HashMap<>();
        for (FeatureFlagEntity row : repository.findByOrgId(orgId)) {
            flags.put(row.getFeatureKey(), !Boolean.FALSE.equals(row.getEnabled()));
        }
        cache.put(orgId, new Cached(flags, Instant.now().plus(Duration.ofSeconds(TTL_SECONDS))));
        return flags;
    }

    private static FeatureFlagEntity newRow(String orgId, Feature feature, boolean enabled) {
        FeatureFlagEntity row = new FeatureFlagEntity();
        row.setOrgId(orgId);
        row.setFeatureKey(feature.key());
        row.setFeatureName(feature.label());
        row.setEnabled(enabled);
        LocalDateTime now = LocalDateTime.now();
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        return row;
    }
}
