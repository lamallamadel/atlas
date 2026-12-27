package com.example.backend.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.repository.UserPreferencesRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot T4 : préférences d'un utilisateur ({@code /api/v1/user-preferences/{userId}/…}) et langue
 * ({@code /api/user-preferences/locale}). Chacun les siennes, l'administrateur celles de son
 * agence. Écritures permises en lecture seule (préférences exclues du garde d'abonnement). Pas de
 * module.
 */
@BackendE2ETest
class UserPreferencesActionsBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-PREF-A";
    private static final String B = "ORG-PREF-B";
    private static final String BASE = "/api/v1/user-preferences/";

    @Autowired private AgencyStates agencies;
    @Autowired private UserPreferencesRepository preferences;
    @PersistenceContext private EntityManager entityManager;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String sub, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, sub, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private void clearSession() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void anAgentChangesItsOwnPreferences() throws Exception {
        String me = "agent-pref";
        send(
                        as(put(BASE + me + "/widget-settings"), A, me, "AGENT"),
                        Map.of("kpi", Map.of("period", "30d")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.widgetSettings.kpi.period").value("30d"));
        mockMvc.perform(
                        as(
                                post(BASE + me + "/apply-template").param("template", "manager"),
                                A,
                                me,
                                "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleTemplate").value("manager"));
        send(as(put(BASE + me + "/tour-progress"), A, me, "AGENT"), Map.of("dashboard", true))
                .andExpect(status().isOk());
        mockMvc.perform(as(get(BASE + me + "/tour-progress"), A, me, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dashboard").value(true));

        String exported =
                mockMvc.perform(as(post(BASE + me + "/export"), A, me, "AGENT"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        send(
                        as(post(BASE + me + "/import"), A, me, "AGENT"),
                        Map.of("widgetSettings", Map.of("kpi", Map.of("period", "7d"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.widgetSettings.kpi.period").value("7d"));
        assertThat(exported).contains("widgetSettings");

        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(me, A)).isPresent();
    }

    /** Une seule ligne par membre et par agence : réglages et visites guidées ensemble. */
    @Test
    void categorySettingsShareTheRowAndStayInTheirAgency() throws Exception {
        String me = "agent-reglages";
        String settings = "/api/v1/user/preferences";
        send(as(put(BASE + me + "/tour-progress"), A, me, "AGENT"), Map.of("dashboard", true))
                .andExpect(status().isOk());
        mockMvc.perform(as(get(settings), A, me, "AGENT")).andExpect(status().isOk());
        send(
                        as(put(settings + "/ui"), A, me, "AGENT"),
                        Map.of("preferences", Map.of("theme", "dark")))
                .andExpect(status().isOk());
        clearSession();

        assertThat(preferences.findByUserIdAndOrgId(me, A).orElseThrow().getTourProgress())
                .containsEntry("dashboard", true);
        // La lecture complète, déjà faite avant, montre le nouveau réglage.
        mockMvc.perform(as(get(settings), A, me, "AGENT"))
                .andExpect(jsonPath("$.ui.theme").value("dark"));
        mockMvc.perform(as(get(settings + "/ui"), B, me, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferences.theme").value(org.hamcrest.Matchers.not("dark")));

        mockMvc.perform(as(post(settings + "/reset"), A, me, "AGENT")).andExpect(status().isOk());
        clearSession();
        var row = preferences.findByUserIdAndOrgId(me, A).orElseThrow();
        assertThat(row.getPreferences()).isNull();
        assertThat(row.getTourProgress()).containsEntry("dashboard", true);
    }

    @Test
    void aColleaguesPreferencesAreClosedButTheAdminManagesThem() throws Exception {
        String colleague = "collegue-pref";
        for (String path : List.of("/widget-settings", "/tour-progress")) {
            send(as(put(BASE + colleague + path), A, "autre-agent", "AGENT"), Map.of("x", 1))
                    .andExpect(status().isForbidden());
        }
        for (String path : List.of("/apply-template?template=agent", "/export", "/import")) {
            send(as(post(BASE + colleague + path), A, "autre-agent", "MANAGER"), Map.of())
                    .andExpect(status().isForbidden());
        }
        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(colleague, A)).isEmpty();

        mockMvc.perform(
                        as(
                                post(BASE + colleague + "/apply-template")
                                        .param("template", "agent"),
                                A,
                                "admin-pref",
                                "ADMIN"))
                .andExpect(status().isOk());
        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(colleague, A)).isPresent();
        // L'administrateur de B n'atteint que son agence : rien ne change dans A.
        send(as(put(BASE + colleague + "/widget-settings"), B, "admin-b", "ADMIN"), Map.of("b", 1))
                .andExpect(status().isOk());
        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(colleague, A).orElseThrow().getWidgetSettings())
                .isNull();
        assertThat(preferences.findByUserIdAndOrgId(colleague, B)).isPresent();
    }

    @Test
    void invalidTemplatesOrConfigurationsAreRefused() throws Exception {
        String me = "agent-invalide";
        mockMvc.perform(
                        as(
                                post(BASE + me + "/apply-template").param("template", "pirate"),
                                A,
                                me,
                                "AGENT"))
                .andExpect(status().isBadRequest());
        send(
                        as(post(BASE + me + "/import"), A, me, "AGENT"),
                        Map.of("dashboardLayout", "pas un objet"))
                .andExpect(status().isBadRequest());
        send(as(post(BASE + me + "/import"), A, me, "AGENT"), Map.of("roleTemplate", 42))
                .andExpect(status().isBadRequest());
        send(as(post("/api/user-preferences/locale"), A, me, "AGENT"), Map.of("locale", "de"))
                .andExpect(status().isBadRequest());
        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(me, A)).isEmpty();
    }

    @Test
    void theLanguageIsSavedForTheSignedInUser() throws Exception {
        String me = "agent-langue";
        send(as(post("/api/user-preferences/locale"), A, me, "AGENT"), Map.of("locale", "ar"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locale").value("ar"));
        mockMvc.perform(as(get("/api/user-preferences/locale"), A, me, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.locale").value("ar"));
        mockMvc.perform(as(get("/api/user-preferences/locale"), A, "autre-langue", "AGENT"))
                .andExpect(jsonPath("$.locale").value("fr"));
        clearSession();
        assertThat(preferences.findByUserIdAndOrgId(me, A).orElseThrow().getLanguage())
                .isEqualTo("ar");
    }

    @Test
    void preferencesStayWritableInAReadOnlyAgency() throws Exception {
        agencies.readOnly(A);
        String me = "agent-lecture";
        send(as(put(BASE + me + "/widget-settings"), A, me, "AGENT"), Map.of("k", 1))
                .andExpect(status().isOk());
        send(as(post("/api/user-preferences/locale"), A, me, "AGENT"), Map.of("locale", "en"))
                .andExpect(status().isOk());
    }
}
