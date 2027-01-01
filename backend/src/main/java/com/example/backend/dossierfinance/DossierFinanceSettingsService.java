package com.example.backend.dossierfinance;

import com.example.backend.entity.OrganizationSettings;
import com.example.backend.repository.OrganizationSettingsRepository;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Seuil du taux d'effort d'une agence ({@code organization_settings}, section {@value #SECTION},
 * SF-03 EX-CRM-068). Au-dessus du seuil, la carte « Solvabilité » conseille un garant ; rien n'est
 * bloqué.
 */
@Service
public class DossierFinanceSettingsService {

    static final String SECTION = "dossierFinance";
    static final String THRESHOLD_KEY = "effortThresholdPercent";
    public static final int DEFAULT_THRESHOLD = 33;
    public static final int MIN_THRESHOLD = 10;
    public static final int MAX_THRESHOLD = 60;

    /**
     * @param effortThresholdPercent part du revenu net au-delà de laquelle le loyer pèse trop
     * @param defaultThresholdPercent seuil d'Atlas, appliqué tant que l'agence n'a rien réglé
     */
    public record Settings(
            int effortThresholdPercent,
            int defaultThresholdPercent,
            int minThresholdPercent,
            int maxThresholdPercent) {}

    private final OrganizationSettingsRepository settings;

    public DossierFinanceSettingsService(OrganizationSettingsRepository settings) {
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public Settings get(String orgId) {
        return settings(threshold(orgId));
    }

    @Transactional(readOnly = true)
    public int threshold(String orgId) {
        return settings.findByOrgId(orgId)
                .map(OrganizationSettings::getSettings)
                .map(all -> all.get(SECTION))
                .filter(Map.class::isInstance)
                .map(section -> ((Map<?, ?>) section).get(THRESHOLD_KEY))
                .filter(Number.class::isInstance)
                .map(value -> ((Number) value).intValue())
                .filter(value -> value >= MIN_THRESHOLD && value <= MAX_THRESHOLD)
                .orElse(DEFAULT_THRESHOLD);
    }

    /** Réservé à l'administrateur de l'agence (contrôlé par la route). */
    @Transactional
    public Settings update(String orgId, Integer effortThresholdPercent) {
        if (effortThresholdPercent == null
                || effortThresholdPercent < MIN_THRESHOLD
                || effortThresholdPercent > MAX_THRESHOLD) {
            throw new IllegalArgumentException(
                    "Le seuil du taux d'effort va de "
                            + MIN_THRESHOLD
                            + " à "
                            + MAX_THRESHOLD
                            + " %.");
        }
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
        Map<String, Object> section = new HashMap<>();
        section.put(THRESHOLD_KEY, effortThresholdPercent);
        all.put(SECTION, section);
        entity.setSettings(all);
        settings.save(entity);
        return settings(effortThresholdPercent);
    }

    private static Settings settings(int threshold) {
        return new Settings(threshold, DEFAULT_THRESHOLD, MIN_THRESHOLD, MAX_THRESHOLD);
    }
}
