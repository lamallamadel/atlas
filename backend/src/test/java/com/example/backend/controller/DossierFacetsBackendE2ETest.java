package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.ReferentialEntity;
import com.example.backend.entity.WorkflowDefinition;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.ReferentialRepository;
import com.example.backend.repository.WorkflowDefinitionRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Liste des dossiers par type (SF-03 EX-CRM-049 et 050) : compteurs par type et par étape, et
 * filtre sur l'étape exacte. Critères CA-CRM-15 et CA-CRM-16.
 *
 * <p>Routes de lecture : ni donnée à valider (400), ni abonnement en lecture seule (402), ni module
 * à activer, ni rejeu.
 */
@BackendE2ETest
class DossierFacetsBackendE2ETest extends BaseBackendE2ETest {

    /**
     * Agence propre au test : le réglage « mes dossiers » ne déborde pas sur les autres classes.
     */
    private static final String ORG = "ORG-FACETS";

    private static final String OTHER = "ORG-FACETS-2";
    private static final String SALE = "CRM_MANDATE_SALE";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossierRepository;
    @Autowired private WorkflowDefinitionRepository workflowDefinitionRepository;
    @Autowired private ReferentialRepository referentialRepository;
    @PersistenceContext private EntityManager entityManager;

    private RequestPostProcessor amine;
    private RequestPostProcessor salma;
    private RequestPostProcessor manager;
    private RequestPostProcessor admin;

    private long offer;
    private long negotiation;

    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private MockHttpServletRequestBuilder org(MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, ORG);
    }

    private long dossier(
            String org,
            String name,
            String caseType,
            String code,
            DossierStatus status,
            String agent) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withLeadName(name)
                        .withCaseType(caseType)
                        .withStatus(status)
                        .persist();
        d.setStatusCode(code);
        d.setAssignedTo(agent);
        return dossierRepository.save(d).getId();
    }

    private void restrict(boolean on) throws Exception {
        fresh();
        mockMvc.perform(
                        org(put("/api/v1/team/settings"))
                                .with(admin)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"))
                .andExpect(status().isOk());
        fresh();
    }

    private JsonNode json(MockHttpServletRequestBuilder request, RequestPostProcessor user)
            throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(org(request).with(user))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private Map<String, Long> counts(JsonNode list, String key) {
        Map<String, Long> counts = new LinkedHashMap<>();
        list.forEach(n -> counts.put(n.get(key).asText(), n.get("count").asLong()));
        return counts;
    }

    @BeforeEach
    void setUp() throws Exception {
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        manager = asUser(ORG, "manager-1", "MANAGER");
        admin = asUser(ORG, "admin-1", "ADMIN");
        restrict(false);

        dossier(ORG, "Achat Amine", "CRM_LEAD_BUY", "CRM_NEW", DossierStatus.NEW, "agent-amine");
        dossier(
                ORG,
                "Achat Salma",
                "CRM_LEAD_BUY",
                "CRM_QUALIFIED",
                DossierStatus.QUALIFIED,
                "agent-salma");
        dossier(
                ORG,
                "Location Salma",
                "CRM_LEAD_RENT",
                "CRM_NEW",
                DossierStatus.NEW,
                "agent-salma");
        dossier(ORG, "Prospect libre", "CRM_LEAD", "CRM_NEW", DossierStatus.NEW, null);
        offer =
                dossier(
                        ORG,
                        "Vendeur Offre",
                        SALE,
                        DossierWorkflowCatalog.OFFER_RECEIVED,
                        DossierStatus.APPOINTMENT,
                        "agent-amine");
        negotiation =
                dossier(
                        ORG,
                        "Vendeur Négociation",
                        SALE,
                        DossierWorkflowCatalog.NEGOTIATION,
                        DossierStatus.APPOINTMENT,
                        "agent-salma");
        dossier(
                OTHER,
                "Vendeur Autre Agence",
                SALE,
                DossierWorkflowCatalog.OFFER_RECEIVED,
                DossierStatus.APPOINTMENT,
                null);
        fresh();
    }

    @Test
    void les_compteurs_par_type_font_le_total_de_la_liste() throws Exception {
        JsonNode facets = json(get("/api/v1/dossiers/facets"), manager);

        assertThat(counts(facets.get("types"), "caseType"))
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("CRM_LEAD_BUY", 2L, "CRM_LEAD_RENT", 1L, "CRM_LEAD", 1L, SALE, 2L));
        long listed = json(get("/api/v1/dossiers"), manager).get("totalElements").asLong();
        assertThat(facets.get("total").asLong()).isEqualTo(6).isEqualTo(listed);
        // Sans type choisi : les six états communs, et aucune étape de type.
        assertThat(counts(facets.get("statuses"), "status"))
                .containsExactly(
                        Map.entry("NEW", 3L),
                        Map.entry("QUALIFYING", 0L),
                        Map.entry("QUALIFIED", 1L),
                        Map.entry("APPOINTMENT", 2L),
                        Map.entry("WON", 0L),
                        Map.entry("LOST", 0L));
        assertThat(facets.get("stages")).isEmpty();
    }

    /** R-CRM-11 : sans type choisi, l'écran lit aussi les six états communs, mots compris. */
    @Test
    void CA_CRM_44_les_six_etats_communs_portent_leur_libelle_leur_code_et_leur_issue()
            throws Exception {
        JsonNode statuses = json(get("/api/v1/dossiers/facets"), manager).get("statuses");

        List<String> lines = new java.util.ArrayList<>();
        statuses.forEach(
                s ->
                        lines.add(
                                String.join(
                                        " | ",
                                        s.get("status").asText(),
                                        s.get("statusCode").asText(),
                                        s.get("label").asText(),
                                        s.get("stage").asText())));
        assertThat(lines)
                .containsExactly(
                        "NEW | CRM_NEW | Nouveau | OPEN",
                        "QUALIFYING | CRM_QUALIFYING | En qualification | OPEN",
                        "QUALIFIED | CRM_QUALIFIED | Qualifié | OPEN",
                        "APPOINTMENT | CRM_VISIT_PLANNED | Rendez-vous | OPEN",
                        "WON | CRM_CLOSED_WON | Gagné | WON",
                        "LOST | CRM_CLOSED_LOST | Perdu | LOST");
        // Un état par valeur de l'énumération : en ajouter un l'ajoute ici sans toucher l'écran.
        assertThat(statuses).hasSize(DossierStatus.values().length);
        // Avec un type choisi, les états communs restent rendus, comptés dans ce type.
        JsonNode typed =
                json(get("/api/v1/dossiers/facets").param("caseType", SALE), manager)
                        .get("statuses");
        assertThat(typed.get(3).get("label").asText()).isEqualTo("Rendez-vous");
        assertThat(typed.get(3).get("count").asLong()).isEqualTo(2);
    }

    @Test
    void une_autre_agence_ne_compte_que_ses_dossiers() throws Exception {
        mockMvc.perform(
                        get("/api/v1/dossiers/facets")
                                .header(TENANT_HEADER, OTHER)
                                .with(asUser(OTHER, "manager-2", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.types.length()").value(1))
                .andExpect(jsonPath("$.types[0].caseType").value(SALE))
                .andExpect(jsonPath("$.types[0].count").value(1));
    }

    @Test
    void les_compteurs_suivent_l_agent_et_la_recherche_pas_le_type_choisi() throws Exception {
        JsonNode mine = json(get("/api/v1/dossiers/facets").param("assignee", "me"), amine);
        assertThat(counts(mine.get("types"), "caseType"))
                .containsExactlyInAnyOrderEntriesOf(Map.of("CRM_LEAD_BUY", 1L, SALE, 1L));

        JsonNode free = json(get("/api/v1/dossiers/facets").param("assignee", "unassigned"), amine);
        assertThat(counts(free.get("types"), "caseType"))
                .containsExactly(Map.entry("CRM_LEAD", 1L));

        JsonNode found = json(get("/api/v1/dossiers/facets").param("q", "vendeur"), manager);
        assertThat(counts(found.get("types"), "caseType")).containsExactly(Map.entry(SALE, 2L));

        // Un type choisi ne vide pas les autres compteurs : l'agent passe de l'un à l'autre.
        JsonNode sale = json(get("/api/v1/dossiers/facets").param("caseType", SALE), manager);
        assertThat(sale.get("total").asLong()).isEqualTo(6);
        assertThat(counts(sale.get("types"), "caseType")).hasSize(4);
    }

    @Test
    void CA_CRM_15_avec_mes_dossiers_un_agent_ne_compte_que_les_siens() throws Exception {
        restrict(true);

        JsonNode facets = json(get("/api/v1/dossiers/facets"), amine);
        // Ses deux dossiers et celui à attribuer ; ceux de sa collègue ne sont pas comptés.
        assertThat(counts(facets.get("types"), "caseType"))
                .containsExactlyInAnyOrderEntriesOf(
                        Map.of("CRM_LEAD_BUY", 1L, "CRM_LEAD", 1L, SALE, 1L));
        long listed = json(get("/api/v1/dossiers"), amine).get("totalElements").asLong();
        long sum = 0;
        for (JsonNode t : facets.get("types")) {
            sum += t.get("count").asLong();
        }
        assertThat(sum).isEqualTo(3).isEqualTo(listed).isEqualTo(facets.get("total").asLong());

        JsonNode stages = json(get("/api/v1/dossiers/facets").param("caseType", SALE), amine);
        assertThat(counts(stages.get("stages"), "statusCode"))
                .containsEntry(DossierWorkflowCatalog.OFFER_RECEIVED, 1L)
                .containsEntry(DossierWorkflowCatalog.NEGOTIATION, 0L);

        // Le manager compte toujours toute l'agence.
        assertThat(json(get("/api/v1/dossiers/facets"), manager).get("total").asLong())
                .isEqualTo(6);
    }

    @Test
    void CA_CRM_16_le_filtre_porte_sur_l_etape_exacte() throws Exception {
        // L'état commun confond les deux mandats ; l'étape exacte les sépare.
        mockMvc.perform(
                        org(get("/api/v1/dossiers"))
                                .param("caseType", SALE)
                                .param("status", "APPOINTMENT")
                                .with(manager))
                .andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(
                        org(get("/api/v1/dossiers"))
                                .param("caseType", SALE)
                                .param("statusCode", DossierWorkflowCatalog.OFFER_RECEIVED)
                                .with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(offer));
        mockMvc.perform(
                        org(get("/api/v1/dossiers"))
                                .param("statusCode", DossierWorkflowCatalog.NEGOTIATION)
                                .with(manager))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(negotiation));
        // Une étape sans dossier, ou inconnue : liste vide, pas d'erreur.
        mockMvc.perform(
                        org(get("/api/v1/dossiers"))
                                .param("statusCode", "CRM_LISTED")
                                .with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        // Un nom d'état hérité vaut son code : NEW se lit CRM_NEW.
        mockMvc.perform(org(get("/api/v1/dossiers")).param("statusCode", "NEW").with(manager))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void CA_CRM_16_les_etapes_d_un_type_suivent_le_modele_systeme() throws Exception {
        JsonNode facets = json(get("/api/v1/dossiers/facets").param("caseType", SALE), manager);

        List<String> codes = new ArrayList<>();
        facets.get("stages").forEach(n -> codes.add(n.get("statusCode").asText()));
        assertThat(codes)
                .containsExactlyElementsOf(
                        DossierWorkflowCatalog.systemWorkflow(SALE).orElseThrow().stateCodes());
        Map<String, Long> counts = counts(facets.get("stages"), "statusCode");
        assertThat(counts.get(DossierWorkflowCatalog.OFFER_RECEIVED)).isEqualTo(1);
        assertThat(counts.get(DossierWorkflowCatalog.NEGOTIATION)).isEqualTo(1);
        assertThat(counts.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(2);
        // Libellé du référentiel de l'agence et issue de l'étape.
        for (JsonNode n : facets.get("stages")) {
            if (DossierWorkflowCatalog.OFFER_RECEIVED.equals(n.get("statusCode").asText())) {
                assertThat(n.get("label").asText()).isEqualTo("Offre reçue");
                assertThat(n.get("stage").asText()).isEqualTo("OPEN");
            }
        }
        // Les états communs comptent dans le type choisi.
        assertThat(counts(facets.get("statuses"), "status")).containsEntry("APPOINTMENT", 2L);
    }

    @Test
    void CA_CRM_16_une_agence_qui_a_publie_son_workflow_voit_ses_etapes_dans_son_ordre()
            throws Exception {
        WorkflowDefinition def = new WorkflowDefinition();
        def.setOrgId(ORG);
        def.setName("Mandat court");
        def.setCaseType(SALE);
        def.setVersion(1);
        def.setIsActive(true);
        def.setIsPublished(true);
        def.setInitialState(DossierWorkflowCatalog.MANDATE_SIGNED);
        def.setStatesJson(
                List.of(
                        Map.of(
                                "stateCode",
                                DossierWorkflowCatalog.MANDATE_SIGNED,
                                "isInitial",
                                true),
                        Map.of("stateCode", DossierWorkflowCatalog.OFFER_RECEIVED),
                        Map.of("stateCode", DossierWorkflowCatalog.LISTED),
                        Map.of("stateCode", "CRM_CLOSED_LOST", "isFinal", true)));
        def.setTransitionsJson(
                List.of(
                        Map.of(
                                "fromState",
                                DossierWorkflowCatalog.MANDATE_SIGNED,
                                "toState",
                                DossierWorkflowCatalog.OFFER_RECEIVED)));
        workflowDefinitionRepository.saveAndFlush(def);
        fresh();

        JsonNode facets = json(get("/api/v1/dossiers/facets").param("caseType", SALE), manager);

        // Ses quatre étapes dans son ordre, puis l'étape que son workflow ne connaît plus mais où
        // un dossier se trouve encore : il reste atteignable par le filtre.
        assertThat(counts(facets.get("stages"), "statusCode"))
                .containsExactly(
                        Map.entry(DossierWorkflowCatalog.MANDATE_SIGNED, 0L),
                        Map.entry(DossierWorkflowCatalog.OFFER_RECEIVED, 1L),
                        Map.entry(DossierWorkflowCatalog.LISTED, 0L),
                        Map.entry("CRM_CLOSED_LOST", 0L),
                        Map.entry(DossierWorkflowCatalog.NEGOTIATION, 1L));
    }

    @Test
    void une_etape_renommee_par_l_agence_porte_son_libelle() throws Exception {
        ReferentialEntity row =
                referentialRepository
                        .findByOrgIdAndCategoryAndCode(
                                ORG, "CASE_STATUS", DossierWorkflowCatalog.OFFER_RECEIVED)
                        .orElseGet(ReferentialEntity::new);
        row.setOrgId(ORG);
        row.setCategory("CASE_STATUS");
        row.setCode(DossierWorkflowCatalog.OFFER_RECEIVED);
        row.setLabel("Offre déposée");
        referentialRepository.saveAndFlush(row);
        fresh();

        JsonNode facets = json(get("/api/v1/dossiers/facets").param("caseType", SALE), manager);

        Map<String, String> labels = new LinkedHashMap<>();
        facets.get("stages")
                .forEach(n -> labels.put(n.get("statusCode").asText(), n.get("label").asText()));
        // Le mot de l'agence pour l'étape renommée, le libellé système pour les autres.
        assertThat(labels)
                .containsEntry(DossierWorkflowCatalog.OFFER_RECEIVED, "Offre déposée")
                .containsEntry(DossierWorkflowCatalog.NEGOTIATION, "Négociation");
    }

    @Test
    void les_demandes_de_demo_restent_reservees_a_l_equipe_atlas() throws Exception {
        mockMvc.perform(
                        org(get("/api/v1/dossiers/facets"))
                                .param("caseType", "CRM_LEAD_B2B_DEMO")
                                .with(manager))
                .andExpect(status().isForbidden());
    }

    @Test
    void un_compte_sans_role_d_agence_ne_lit_pas_les_compteurs() throws Exception {
        mockMvc.perform(org(get("/api/v1/dossiers/facets")).with(asUser(ORG, "owner-1", "OWNER")))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ export (EX-CRM-083)
    // Route de lecture : ni abonnement en lecture seule, ni rejeu. Module coupé : couvert par la
    // garde commune des modules ; un type inconnu rend un fichier sans ligne, comme la liste.

    /** Lignes du fichier, sans l'en-tête ni les guillemets. */
    private List<String> exported(RequestPostProcessor user, String... params) throws Exception {
        MockHttpServletRequestBuilder request =
                org(get("/api/v1/leads/export")).param("columns", "name,case_type,status_code");
        for (int i = 0; i < params.length; i += 2) {
            request = request.param(params[i], params[i + 1]);
        }
        String csv =
                mockMvc.perform(request.with(user))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        List<String> lines = new ArrayList<>(List.of(csv.replace("\"", "").split("\\R")));
        assertThat(lines.remove(0)).isEqualTo("name,case_type,status_code");
        return lines;
    }

    @Test
    void CA_CRM_45_l_export_reprend_le_type_et_l_etape_exacte_de_la_liste() throws Exception {
        // Sans type : tous les dossiers de l'agence, et eux seuls.
        assertThat(exported(manager)).hasSize(6).noneMatch(l -> l.contains("Autre Agence"));

        assertThat(exported(manager, "caseType", SALE))
                .containsExactlyInAnyOrder(
                        "Vendeur Offre,CRM_MANDATE_SALE,CRM_OFFER_RECEIVED",
                        "Vendeur Négociation,CRM_MANDATE_SALE,CRM_NEGOTIATION");
        // L'étape exacte : « Offre reçue » ne ramène pas le mandat en négociation, que l'état
        // commun « Rendez-vous » confond avec lui.
        assertThat(exported(manager, "caseType", SALE, "statusCode", "CRM_OFFER_RECEIVED"))
                .containsExactly("Vendeur Offre,CRM_MANDATE_SALE,CRM_OFFER_RECEIVED");
        assertThat(exported(manager, "caseType", SALE, "status", "APPOINTMENT")).hasSize(2);
        assertThat(exported(manager, "caseType", "CRM_LEAD_BUY", "status", "QUALIFIED"))
                .containsExactly("Achat Salma,CRM_LEAD_BUY,CRM_QUALIFIED");
        // Une étape d'un autre type : aucune ligne, jamais une erreur.
        assertThat(exported(manager, "caseType", "CRM_LEAD_BUY", "statusCode", "CRM_LISTED"))
                .isEmpty();
    }

    @Test
    void l_export_par_type_suit_les_droits_de_la_liste() throws Exception {
        restrict(true);
        assertThat(exported(amine, "caseType", SALE))
                .containsExactly("Vendeur Offre,CRM_MANDATE_SALE,CRM_OFFER_RECEIVED");
        restrict(false);

        mockMvc.perform(
                        org(get("/api/v1/leads/export"))
                                .param("caseType", "CRM_LEAD_B2B_DEMO")
                                .with(manager))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        org(get("/api/v1/leads/export"))
                                .param("caseType", SALE)
                                .with(asUser(ORG, "owner-1", "OWNER")))
                .andExpect(status().isForbidden());
    }
}
