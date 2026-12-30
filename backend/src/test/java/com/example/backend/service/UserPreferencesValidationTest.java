package com.example.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.backend.entity.UserPreferencesEntity;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.repository.SystemConfigRepository;
import com.example.backend.repository.UserPreferencesRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Les préférences enregistrées par catégorie sont contrôlées par un schéma JSON. */
class UserPreferencesValidationTest {

    private final UserPreferencesRepository repository = mock(UserPreferencesRepository.class);
    private final UserPreferencesService service =
            new UserPreferencesService(
                    repository,
                    mock(OrganizationSettingsRepository.class),
                    mock(SystemConfigRepository.class),
                    new ObjectMapper());

    @BeforeEach
    void setUp() {
        when(repository.findByUserIdAndOrgId(eq("u"), any())).thenReturn(Optional.empty());
        when(repository.save(any(UserPreferencesEntity.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void desPreferencesValidesSontEnregistrees() {
        saved("ui", Map.of("theme", "dark", "sidebarCollapsed", true, "autre", 1));
        saved("notifications", Map.of("quietHours", Map.of("start", "22:00", "end", "07:30")));
        saved("formats", Map.of("locale", "fr-MA", "currency", "MAD", "dateFormat", "dd/MM/yyyy"));
        saved("shortcuts", Map.of("recherche", Map.of("keys", List.of("ctrl", "k"))));
    }

    @Test
    void uneValeurHorsListeEstRefusee() {
        refused("ui", Map.of("theme", "rose"), "theme");
        refused("formats", Map.of("dateFormat", "yy"), "dateFormat");
    }

    @Test
    void unMauvaisTypeEstRefuse() {
        refused("ui", Map.of("sidebarCollapsed", "oui"), "sidebarCollapsed");
        refused("notifications", Map.of("channels", Map.of("taskAssigned", 1)), "taskAssigned");
    }

    @Test
    void unFormatInvalideEstRefuse() {
        refused("notifications", Map.of("quietHours", Map.of("start", "25:00")), "start");
        refused("formats", Map.of("currency", "mad"), "currency");
    }

    @Test
    void unChampObligatoireOuInconnuEstSignale() {
        refused("shortcuts", Map.of("recherche", Map.of("enabled", true)), "keys");
        refused("shortcuts", Map.of("a b", Map.of("keys", List.of("k"))), "a b");
        refused(
                "ui",
                Map.of(
                        "dashboardLayout",
                        Map.of("widgets", List.of(Map.of("type", "kpi", "x", -1)))),
                "widgets");
    }

    @Test
    void toutesLesErreursSontListees() {
        assertThatThrownBy(
                        () ->
                                service.setPreferencesByCategory(
                                        "u", "ui", Map.of("theme", "rose", "density", "x")))
                .hasMessageContaining("theme")
                .hasMessageContaining("density");
    }

    private void saved(String category, Map<String, Object> preferences) {
        assertThat(service.setPreferencesByCategory("u", category, preferences))
                .isEqualTo(preferences);
    }

    private void refused(String category, Map<String, Object> preferences, String field) {
        assertThatThrownBy(() -> service.setPreferencesByCategory("u", category, preferences))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Validation failed for category " + category)
                .hasMessageContaining(field);
        verify(repository, never()).save(any());
    }

    @Test
    void lesReglagesDeRaccourcisDeLEcranSontAcceptes() {
        saved(
                "shortcuts",
                Map.of("keyboardShortcutsEnabled", false, "commandPaletteShortcut", "Ctrl+K"));
        saved("ui", Map.of("density", "normal"));
        saved("formats", Map.of("dateFormat", "d MMMM yyyy", "numberFormat", "fr-FR"));
    }

    @Test
    void unRaccourciDUnAutreTypeEstRefuse() {
        refused("shortcuts", Map.of("keyboardShortcutsEnabled", 3), "keyboardShortcutsEnabled");
    }

    @Test
    void lesFormatsParDefautSontCeuxDuMaroc() {
        assertThat(service.getPreferencesByCategory("u", "formats"))
                .containsEntry("currency", "MAD")
                .containsEntry("timezone", "Africa/Casablanca");
    }
}
