package com.example.backend.entitlement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.backend.entity.FeatureFlagEntity;
import com.example.backend.repository.FeatureFlagRepository;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * Modules coupés par défaut (décision du 14/12/2026) : Coop habitat reste masqué tant que le
 * super-admin ne l'active pas pour une agence. L'API publique est ouverte à toutes les agences
 * depuis SF-20, lot 3.5 (EX-API-017). Les tests d'intégration tournent avec tous les modules actifs
 * ; celui-ci garde l'état par défaut de la production.
 */
class EntitlementDefaultsTest {

    private static final String ORG = "org-defaults";

    /** Une liste d'exemple, pour vérifier le mécanisme. */
    private static final String LAUNCH_DEFAULT = "module.coop_habitat,addon.public_api";

    @Test
    void productionDefaultTurnsOffCoopAndMeeting_thePublicApiIsOpen() {
        Properties props = new Properties();
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        props.putAll(yaml.getObject());
        assertThat(props.getProperty("atlas.features.off-by-default"))
                .contains("module.coop_habitat", "module.meeting")
                // SF-33, EX-AGT-120 : chaque agent IA a sa clé, coupée tant que son lot n'est pas
                // livré.
                .contains("module.agent.portal", "module.agent.follow_up")
                // Lot 3 livré : la diffusion des annonces est ouverte aux agences.
                .doesNotContain("module.agent.syndication")
                // Lot 4.3 livré : l'estimation du bien est ouverte aux agences (EX-AGT-097).
                .doesNotContain("module.agent.valuation")
                // SF-03, R-CRM-19 : financement et solvabilité, fermés tant que le juriste n'a pas
                // validé.
                .contains("module.dossier_finance")
                .doesNotContain("addon.public_api");
    }

    /**
     * CA-AGT-071 : avec la liste de {@code application.yml}, sans variable {@code
     * ATLAS_FEATURES_OFF_BY_DEFAULT} et sans ligne {@code feature_flag}, l'estimation du bien est
     * ouverte ; l'assistant du portail et le suivi des leads restent coupés.
     */
    @Test
    void withTheShippedListAndNoRowTheValuationAgentIsOpen() {
        Properties props = new Properties();
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        props.putAll(yaml.getObject());
        String raw = props.getProperty("atlas.features.off-by-default");
        String prefix = "${ATLAS_FEATURES_OFF_BY_DEFAULT:";
        assertThat(raw).startsWith(prefix).endsWith("}");
        String shipped = raw.substring(prefix.length(), raw.length() - 1);
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        EntitlementService service = new EntitlementService(repo, shipped);

        assertThat(service.enabledByDefault(Feature.MODULE_AGENT_VALUATION)).isTrue();
        assertThat(service.isEnabled(ORG, Feature.MODULE_AGENT_VALUATION)).isTrue();
        assertThat(service.isEnabled(ORG, Feature.MODULE_AGENT_SYNDICATION)).isTrue();
        assertThat(service.isEnabled(ORG, Feature.MODULE_AGENT_PORTAL)).isFalse();
        assertThat(service.isEnabled(ORG, Feature.MODULE_AGENT_FOLLOW_UP)).isFalse();
        assertThat(service.isEnabled(ORG, Feature.MODULE_COOP_HABITAT)).isFalse();
    }

    @Test
    void listedModulesAreOffWithoutRow() {
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        EntitlementService service = new EntitlementService(repo, LAUNCH_DEFAULT);

        assertThat(service.isEnabled(ORG, Feature.MODULE_COOP_HABITAT)).isFalse();
        assertThat(service.isEnabled(ORG, Feature.ADDON_PUBLIC_API)).isFalse();
        assertThat(service.isEnabled(ORG, Feature.MODULE_NEUF)).isTrue();
        assertThat(service.isEnabled(ORG, Feature.CORE_DOSSIER)).isTrue();
        assertThatThrownBy(() -> service.require(ORG, Feature.ADDON_PUBLIC_API))
                .isInstanceOf(FeatureDisabledException.class);
        assertThat(service.adminView(ORG))
                .filteredOn(r -> "module.coop_habitat".equals(r.getFeatureKey()))
                .singleElement()
                .satisfies(r -> assertThat(r.getEnabled()).isFalse());
    }

    @Test
    void superAdminRowTurnsModuleOn() {
        FeatureFlagEntity row = new FeatureFlagEntity();
        row.setOrgId(ORG);
        row.setFeatureKey("module.coop_habitat");
        row.setEnabled(true);
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of(row));
        EntitlementService service = new EntitlementService(repo, LAUNCH_DEFAULT);

        assertThat(service.isEnabled(ORG, Feature.MODULE_COOP_HABITAT)).isTrue();
        assertThat(service.isEnabled(ORG, Feature.ADDON_PUBLIC_API)).isFalse();
    }

    @Test
    void emptyListKeepsEveryModuleOn_exceptTheGuardedOnes() {
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        EntitlementService service = new EntitlementService(repo, "");

        for (Feature f : Feature.values()) {
            assertThat(service.isEnabled(ORG, f)).as(f.key()).isEqualTo(!f.guarded());
        }
    }

    /** SF-03 R-CRM-26 : le financement reste fermé quand la liste des modules coupés l'oublie. */
    @Test
    void guardedModuleStaysOffWhenTheListForgetsIt() {
        assertThat(Feature.MODULE_DOSSIER_FINANCE.guarded()).isTrue();
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        // La liste remplacée en production, sans la clé du financement.
        EntitlementService service = new EntitlementService(repo, "module.coop_habitat");

        assertThat(service.isEnabled(ORG, Feature.MODULE_DOSSIER_FINANCE)).isFalse();
        assertThatThrownBy(() -> service.require(ORG, Feature.MODULE_DOSSIER_FINANCE))
                .isInstanceOf(FeatureDisabledException.class);
        assertThat(service.adminView(ORG))
                .filteredOn(r -> "module.dossier_finance".equals(r.getFeatureKey()))
                .singleElement()
                .satisfies(r -> assertThat(r.getEnabled()).isFalse());
        // Un module ordinaire, lui, reste ouvert hors de la liste.
        assertThat(service.isEnabled(ORG, Feature.MODULE_MEETING)).isTrue();
    }

    @Test
    void guardedModuleOpensForOneAgencyWithItsRow() {
        FeatureFlagEntity row = new FeatureFlagEntity();
        row.setOrgId(ORG);
        row.setFeatureKey("module.dossier_finance");
        row.setEnabled(true);
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of(row));
        when(repo.findByOrgId("autre-agence")).thenReturn(List.of());
        EntitlementService service = new EntitlementService(repo, "");

        assertThat(service.isEnabled(ORG, Feature.MODULE_DOSSIER_FINANCE)).isTrue();
        assertThat(service.isEnabled("autre-agence", Feature.MODULE_DOSSIER_FINANCE)).isFalse();
    }

    @Test
    void guardedModuleOpensForAllOnlyWhenItsKeyIsWritten() {
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());

        assertThat(
                        new EntitlementService(repo, "", "module.dossier_finance", null)
                                .isEnabled(ORG, Feature.MODULE_DOSSIER_FINANCE))
                .isTrue();
        // Écrite des deux côtés, la clé reste fermée : la liste des modules coupés l'emporte.
        assertThat(
                        new EntitlementService(
                                        repo,
                                        "module.dossier_finance",
                                        "module.dossier_finance",
                                        null)
                                .isEnabled(ORG, Feature.MODULE_DOSSIER_FINANCE))
                .isFalse();
    }

    @Test
    void productionKeepsTheGuardedListEmpty() {
        Properties props = new Properties();
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        props.putAll(yaml.getObject());
        assertThat(props.getProperty("atlas.features.guarded-open"))
                .isEqualTo("${ATLAS_FEATURES_GUARDED_OPEN:}");
    }
}
