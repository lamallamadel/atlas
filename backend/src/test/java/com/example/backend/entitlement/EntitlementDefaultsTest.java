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
                .contains("module.agent.portal", "module.agent.follow_up", "module.agent.valuation")
                // Lot 3 livré : la diffusion des annonces est ouverte aux agences.
                .doesNotContain("module.agent.syndication")
                // SF-03, R-CRM-19 : financement et solvabilité, fermés tant que le juriste n'a pas
                // validé.
                .contains("module.dossier_finance")
                .doesNotContain("addon.public_api");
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
    void emptyListKeepsEveryModuleOn() {
        FeatureFlagRepository repo = mock(FeatureFlagRepository.class);
        when(repo.findByOrgId(ORG)).thenReturn(List.of());
        EntitlementService service = new EntitlementService(repo, "");

        for (Feature f : Feature.values()) {
            assertThat(service.isEnabled(ORG, f)).as(f.key()).isTrue();
        }
    }
}
