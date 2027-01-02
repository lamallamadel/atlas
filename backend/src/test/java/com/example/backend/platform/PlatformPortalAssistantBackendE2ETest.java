package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.CustomDomainMappingEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.portal.assistant.PortalAssistantSettings;
import com.example.backend.repository.CustomDomainMappingRepository;
import com.example.backend.repository.OrganizationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 6, première demande (EX-AGT-110, CA-AGT-053) : l'équipe Atlas pilote l'assistant du
 * portail commun depuis la console de la plateforme. Son interrupteur et son plafond ne valent que
 * pour le portail commun ; chaque changement laisse une ligne au journal de la plateforme.
 */
@BackendE2ETest
class PlatformPortalAssistantBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "pa-plateforme";
    private static final String AGENCY = "ORG-PA-AGENCE";
    private static final String DOMAIN = "immo-pa.atlas-test.invalid";
    private static final String COMMON = "localhost";
    private static final String ROUTE = "/api/v1/admin/portal-assistant";

    @Autowired private PortalAssistantSettings server;
    @Autowired private PlatformJournal journal;
    @Autowired private OrganizationRepository organizations;
    @Autowired private CustomDomainMappingRepository domains;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void serverOn() {
        server.setEnabled(true);
        server.setDailyCap(PortalAssistantSettings.DAILY_CAP_DEFAULT);
    }

    @AfterEach
    void serverOff() {
        server.setEnabled(false);
        server.setDailyCap(PortalAssistantSettings.DAILY_CAP_DEFAULT);
    }

    private ResultActions change(String body, String role) throws Exception {
        return mockMvc.perform(
                put(ROUTE)
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions change(String body) throws Exception {
        return change(body, "SUPER_ADMIN");
    }

    @Test
    void onlyPlatformCanRunCommonTrials() throws Exception {
        for (String role : java.util.List.of("ADMIN", "MODERATOR", "ACCOUNTANT"))
            mockMvc.perform(
                            post(ROUTE + "/test-runs")
                                    .header(TENANT_HEADER, PLATFORM)
                                    .with(asUser(PLATFORM, "user-1", role)))
                    .andExpect(status().isForbidden());
    }

    private ResultActions current() throws Exception {
        return mockMvc.perform(
                get(ROUTE)
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN")));
    }

    private ResultActions configOn(String host) throws Exception {
        return mockMvc.perform(
                get("/api/v1/portal/assistant/config")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    private ResultActions open(String host) throws Exception {
        return mockMvc.perform(
                post("/api/v1/portal/assistant/conversations")
                        .with(
                                r -> {
                                    r.setServerName(host);
                                    return r;
                                }));
    }

    /** Une agence sur son domaine, dont l'administrateur a allumé l'assistant du portail. */
    private void agencyWithItsAssistantOn() throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(AGENCY);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Immo Pa");
        organizations.save(o);
        CustomDomainMappingEntity m = new CustomDomainMappingEntity();
        m.setOrgId(AGENCY);
        m.setDomain(DOMAIN);
        m.setDnsConfigured(true);
        m.setStatus("active");
        domains.save(m);
        mockMvc.perform(
                        put("/api/v1/agents/portal")
                                .header(TENANT_HEADER, AGENCY)
                                .with(asUser(AGENCY, "admin-pa", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isOk());
    }

    private List<String> journalTargets() {
        return journal.search("PLATFORM", "PORTAL_ASSISTANT_SET", PageRequest.of(0, 50))
                .map(PlatformJournalEntry::getTarget)
                .getContent();
    }

    private Integer rows() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM portal_assistant_settings", Integer.class);
    }

    /**
     * Rien d'enregistré : les propriétés du serveur valent. Le portail commun est allumé sous le
     * coupe-circuit, avec le plafond de la propriété, et l'écran dit que rien n'a été réglé.
     */
    @Test
    void beforeAnySave_theServerPropertiesApply() throws Exception {
        current()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.serverEnabled").value(true))
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.dailyCap").value(PortalAssistantSettings.DAILY_CAP_DEFAULT))
                .andExpect(jsonPath("$.monthlyBudget").doesNotExist())
                .andExpect(jsonPath("$.openedToday").value(0))
                .andExpect(jsonPath("$.saved").value(false))
                .andExpect(jsonPath("$.changedBy").doesNotExist());
        assertThat(rows()).isZero();
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(true));

        // Coupe-circuit du serveur coupé : l'écran le dit, et l'assistant ne travaille pas.
        server.setEnabled(false);
        current()
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.serverEnabled").value(false))
                .andExpect(jsonPath("$.running").value(false));
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(false));
    }

    /**
     * CA-AGT-053 : l'équipe Atlas éteint l'assistant du portail commun. La fenêtre n'y est plus
     * proposée et ses routes répondent 404 ; sur le domaine d'une agence qui a allumé le sien, rien
     * ne change. Le journal de la plateforme garde la ligne, avec son auteur. Rallumé, le portail
     * commun repropose la fenêtre.
     */
    @Test
    void switchedOff_theCommonPortalStopsAndAgencyDomainsKeepTheirs() throws Exception {
        agencyWithItsAssistantOn();
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(true));
        configOn(DOMAIN).andExpect(jsonPath("$.enabled").value(true));

        change("{\"enabled\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.running").value(false))
                .andExpect(jsonPath("$.saved").value(true))
                .andExpect(jsonPath("$.dailyCap").value(PortalAssistantSettings.DAILY_CAP_DEFAULT));

        // État relu : portail commun éteint, domaine de l'agence inchangé.
        current().andExpect(jsonPath("$.enabled").value(false));
        configOn(COMMON)
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.mode").doesNotExist());
        open(COMMON).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/assistant/annonces")).andExpect(status().isNotFound());
        configOn(DOMAIN)
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.mode").value("AGENCY"));
        open(DOMAIN).andExpect(status().isNoContent());
        current().andExpect(jsonPath("$.openedToday").value(0));

        var lines = journal.search("PLATFORM", "PORTAL_ASSISTANT_SET", PageRequest.of(0, 50));
        assertThat(lines.getContent()).hasSize(1);
        assertThat(lines.getContent().get(0).getTarget()).isEqualTo("Éteint");
        assertThat(lines.getContent().get(0).getActorId()).isEqualTo("super-1");

        change("{\"enabled\":true}").andExpect(jsonPath("$.running").value(true));
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(true));
        open(COMMON).andExpect(status().isNoContent());
        current().andExpect(jsonPath("$.openedToday").value(1));
        assertThat(journalTargets()).containsExactlyInAnyOrder("Éteint", "Allumé");
    }

    /**
     * EX-AGT-110 : le plafond du jour et le budget du mois sont enregistrés et remplacent la
     * propriété du serveur. Le plafond enregistré est celui que le portail commun applique : ici
     * ramené en base sous le minimum de l'écran pour l'atteindre en deux fenêtres.
     */
    @Test
    void capAndBudget_areSavedAndTheSavedCapIsTheOneApplied() throws Exception {
        change("{\"dailyCap\":2000,\"monthlyBudget\":4000}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.dailyCap").value(2000))
                .andExpect(jsonPath("$.monthlyBudget").value(4000))
                .andExpect(jsonPath("$.saved").value(true));
        current()
                .andExpect(jsonPath("$.dailyCap").value(2000))
                .andExpect(jsonPath("$.monthlyBudget").value(4000));
        assertThat(journalTargets())
                .containsExactly(
                        "Plafond : 2000 conversations par jour ; budget du mois : 4000 DH");

        // La propriété du serveur ne vaut plus : la ligne enregistrée la remplace.
        server.setDailyCap(1);
        open(COMMON).andExpect(status().isNoContent());

        jdbc.update("UPDATE portal_assistant_settings SET daily_cap = 2");
        entityManager.clear();
        open(COMMON).andExpect(status().isNoContent());
        open(COMMON)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value(containsString("ASSISTANT_DAILY_CAP")));
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(false));
        current().andExpect(jsonPath("$.openedToday").value(2));
    }

    /** Rejeu : le même réglage envoyé deux fois laisse une seule ligne de réglages, inchangée. */
    @Test
    void replay_keepsASingleRowWithTheSameValues() throws Exception {
        change("{\"enabled\":false,\"dailyCap\":500}").andExpect(status().isOk());
        change("{\"enabled\":false,\"dailyCap\":500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.dailyCap").value(500));
        assertThat(rows()).isEqualTo(1);
    }

    /** 400 {@code PORTAL_ASSISTANT_SETTINGS} : rien n'est écrit, ni réglage ni ligne au journal. */
    @Test
    void invalidValues_areRefusedAndNothingIsWritten() throws Exception {
        for (String body :
                List.of(
                        "{}",
                        "{\"dailyCap\":99}",
                        "{\"dailyCap\":20001}",
                        "{\"monthlyBudget\":-1}",
                        "{\"monthlyBudget\":100001}",
                        "{\"enabled\":false,\"dailyCap\":0}")) {
            change(body)
                    .andExpect(status().isBadRequest())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(containsString("PORTAL_ASSISTANT_SETTINGS")));
        }
        assertThat(rows()).isZero();
        assertThat(journalTargets()).isEmpty();
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(true));
    }

    /**
     * 403 pour tout rôle autre que {@code SUPER_ADMIN}, en lecture comme en écriture : un
     * administrateur d'agence ne pilote pas le portail commun, un modérateur et un comptable non
     * plus.
     */
    @Test
    void otherRoles_areRefused() throws Exception {
        for (String role : List.of("ADMIN", "MANAGER", "AGENT", "MODERATOR", "ACCOUNTANT")) {
            change("{\"enabled\":false}", role).andExpect(status().isForbidden());
            mockMvc.perform(
                            get(ROUTE)
                                    .header(TENANT_HEADER, PLATFORM)
                                    .with(asUser(PLATFORM, "user-1", role)))
                    .andExpect(status().isForbidden());
        }
        assertThat(rows()).isZero();
        configOn(COMMON).andExpect(jsonPath("$.enabled").value(true));
    }

    // Cas sans objet pour cette route d'écriture :
    // - 404 autre agence, 404 agent restreint : le réglage n'appartient à aucune agence ; il n'y a
    //   qu'une ligne, celle du portail commun.
    // - 402 lecture seule, 403 module fermé : l'équipe Atlas n'a ni forfait ni module. Pour une
    //   agence, ces refus restent ceux de son propre assistant
    //   (PortalAssistantBackendE2ETest « agencyThatCannotRunItsAssistant_receivesNoVisitor »).
}
