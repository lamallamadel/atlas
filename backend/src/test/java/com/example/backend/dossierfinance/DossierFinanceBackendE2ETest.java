package com.example.backend.dossierfinance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AuditAction;
import com.example.backend.entity.enums.AuditEntityType;
import com.example.backend.repository.ApiKeyRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.DataExportService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Financement de l'acquéreur et solvabilité du locataire (SF-03 EX-CRM-064 à 069, lot 7). Les tests
 * portent d'abord sur les droits et sur ce qui ne doit jamais sortir du dossier (R-CRM-17 à 19) :
 * critères CA-CRM-27 à 32.
 */
@BackendE2ETest
class DossierFinanceBackendE2ETest extends BaseBackendE2ETest {

    /** Agences propres au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-FINANCE";

    private static final String OTHER = "ORG-FINANCE-2";
    private static final String READ_ONLY = "ORG-FINANCE-RO";

    /** Montants reconnaissables : aucune autre donnée du test ne les contient. */
    private static final String DOWN = "431977";

    private static final String LOAN = "1268023";
    private static final String INCOME = "23457";
    private static final String OCCUPATION = "Ingénieure portuaire";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private DataExportService exports;
    @Autowired private ApiKeyRepository apiKeys;
    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;

    private RequestPostProcessor admin;
    private RequestPostProcessor manager;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-finance", "ADMIN");
        manager = asUser(ORG, "manager-finance", "MANAGER");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        agencies.moduleOn(ORG, Feature.MODULE_DOSSIER_FINANCE);
        restrict(false);
    }

    @AfterEach
    void keys() {
        apiKeys.deleteAll(apiKeys.findByOrgId(ORG));
    }

    // ------------------------------------------------------------------ achat

    @Test
    void le_financement_s_enregistre_et_se_relit_avec_ses_ratios() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");

        JsonNode empty = read(amine, buyer);
        assertThat(empty.get("kind").asText()).isEqualTo("FINANCING");
        assertThat(empty.get("filled").asBoolean()).isFalse();
        assertThat(empty.at("/financing/budget").decimalValue()).isEqualByComparingTo("1700000");
        assertThat(empty.at("/financing/capacity").isNull()).isTrue();
        assertThat(empty.get("solvency").isNull()).isTrue();

        JsonNode saved =
                json(
                        call(
                                        ORG,
                                        json(put(url(buyer)), financing(DOWN, LOAN, "IN_PROGRESS")),
                                        amine)
                                .andExpect(status().isOk()));
        assertThat(saved.get("filled").asBoolean()).isTrue();

        JsonNode f = read(amine, buyer).get("financing");
        assertThat(f.get("downPayment").decimalValue()).isEqualByComparingTo(DOWN);
        assertThat(f.get("loanAmount").decimalValue()).isEqualByComparingTo(LOAN);
        assertThat(f.get("bankAgreement").asText()).isEqualTo("IN_PROGRESS");
        assertThat(f.get("capacity").decimalValue()).isEqualByComparingTo("1700000");
        // 431 977 / 1 700 000 = 25,41 % : une décimale, arrondie au plus proche.
        assertThat(f.get("downPaymentShare").decimalValue()).isEqualByComparingTo("25.4");
        assertThat(f.get("coversBudget").asBoolean()).isTrue();
        assertThat(f.get("shortfall").isNull()).isTrue();

        JsonNode state = state(amine, buyer);
        assertThat(state.get("filled").asBoolean()).isTrue();
        assertThat(state.get("canView").asBoolean()).isTrue();
        assertThat(state.get("updatedBy").asText()).isNotBlank();
        assertThat(state.get("updatedAt").asText()).isNotBlank();
        // L'état ne porte aucun montant.
        assertThat(state.toString()).doesNotContain(DOWN, LOAN);

        // Historique : qui a fait quoi, jamais un montant.
        List<ActivityEntity> lines = lines(buyer.getId(), ActivityType.FINANCE_UPDATED);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).endsWith("a mis à jour le financement");
        assertThat(lines.get(0).getContent()).doesNotContain(DOWN, LOAN);
        assertThat(events(buyer.getId(), AuditAction.CREATED)).hasSize(1);
    }

    @Test
    void un_budget_non_couvert_dit_ce_qui_manque() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "2000000");
        call(ORG, json(put(url(buyer)), financing("400000", "1350000", "NONE")), amine)
                .andExpect(status().isOk());

        JsonNode f = read(amine, buyer).get("financing");
        assertThat(f.get("coversBudget").asBoolean()).isFalse();
        assertThat(f.get("shortfall").decimalValue()).isEqualByComparingTo("250000");
        assertThat(f.get("downPaymentShare").decimalValue()).isEqualByComparingTo("20.0");

        // Sans budget décrit dans le projet : ni part, ni verdict.
        Dossier vague = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", null);
        call(ORG, json(put(url(vague)), financing("400000", null, null)), amine)
                .andExpect(status().isOk());
        JsonNode v = read(amine, vague).get("financing");
        assertThat(v.get("capacity").decimalValue()).isEqualByComparingTo("400000");
        assertThat(v.get("budget").isNull()).isTrue();
        assertThat(v.get("downPaymentShare").isNull()).isTrue();
        assertThat(v.get("coversBudget").isNull()).isTrue();
    }

    // ------------------------------------------------------------------ location

    @Test
    void le_taux_d_effort_se_calcule_sur_le_serveur_contre_le_seuil_de_l_agence() throws Exception {
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");
        try {
            call(ORG, json(put(url(tenant)), solvency("PERMANENT", OCCUPATION, INCOME)), amine)
                    .andExpect(status().isOk());

            JsonNode s = read(amine, tenant).get("solvency");
            assertThat(s.get("employmentStatus").asText()).isEqualTo("PERMANENT");
            assertThat(s.get("occupation").asText()).isEqualTo(OCCUPATION);
            assertThat(s.get("monthlyNetIncome").decimalValue()).isEqualByComparingTo(INCOME);
            assertThat(s.get("rent").decimalValue()).isEqualByComparingTo("8000");
            // 8 000 / 23 457 = 34,10 %.
            assertThat(s.get("effortRate").decimalValue()).isEqualByComparingTo("34.1");
            assertThat(s.get("thresholdPercent").asInt()).isEqualTo(33);
            assertThat(s.get("aboveThreshold").asBoolean()).isTrue();

            // L'administrateur relève le seuil : le même dossier passe dessous, sans rien
            // ressaisir.
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 35)), admin)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.effortThresholdPercent").value(35))
                    .andExpect(jsonPath("$.defaultThresholdPercent").value(33));
            JsonNode relaxed = read(amine, tenant).get("solvency");
            assertThat(relaxed.get("thresholdPercent").asInt()).isEqualTo(35);
            assertThat(relaxed.get("aboveThreshold").asBoolean()).isFalse();
        } finally {
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 33)), admin);
        }

        // Sans loyer décrit dans le projet, ou sans revenu : pas de taux d'effort, pas de verdict.
        Dossier vague = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", null);
        call(ORG, json(put(url(vague)), solvency("STUDENT", null, "0")), amine)
                .andExpect(status().isOk());
        JsonNode v = read(amine, vague).get("solvency");
        assertThat(v.get("rent").isNull()).isTrue();
        assertThat(v.get("effortRate").isNull()).isTrue();
        assertThat(v.get("aboveThreshold").isNull()).isTrue();
    }

    @Test
    void le_seuil_se_regle_par_l_administrateur_seul_entre_ses_bornes() throws Exception {
        try {
            call(ORG, get(SETTINGS), amine)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.effortThresholdPercent").value(33))
                    .andExpect(jsonPath("$.minThresholdPercent").value(10))
                    .andExpect(jsonPath("$.maxThresholdPercent").value(60));
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 40)), amine)
                    .andExpect(status().isForbidden());
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 40)), manager)
                    .andExpect(status().isForbidden());
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 5)), admin)
                    .andExpect(status().isBadRequest());
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 61)), admin)
                    .andExpect(status().isBadRequest());
            call(ORG, json(put(SETTINGS), new HashMap<>()), admin)
                    .andExpect(status().isBadRequest());
            call(ORG, get(SETTINGS), admin)
                    .andExpect(jsonPath("$.effortThresholdPercent").value(33));

            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 40)), admin)
                    .andExpect(status().isOk());
            call(ORG, get(SETTINGS), amine)
                    .andExpect(jsonPath("$.effortThresholdPercent").value(40));
            // Le réglage d'une agence ne touche pas sa voisine.
            call(OTHER, get(SETTINGS), asUser(OTHER, "admin-autre", "ADMIN"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.effortThresholdPercent").value(33));
        } finally {
            call(ORG, json(put(SETTINGS), Map.of("effortThresholdPercent", 33)), admin);
        }
    }

    // ------------------------------------------------------------------ refus

    @Test
    void une_donnee_invalide_est_refusee_sans_rien_ecrire() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");

        call(ORG, json(put(url(buyer)), financing("-1", null, null)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(buyer)), financing("9999999999999", null, null)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(buyer)), financing(DOWN, LOAN, "PEUT_ETRE")), amine)
                .andExpect(status().isBadRequest());
        // Un achat ne porte pas de solvabilité, une location pas de financement.
        call(ORG, json(put(url(buyer)), solvency("PERMANENT", null, INCOME)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(tenant)), financing(DOWN, null, null)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(tenant)), solvency("RENTIER", null, INCOME)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(tenant)), solvency("OTHER", "x".repeat(81), INCOME)), amine)
                .andExpect(status().isBadRequest());
        call(ORG, json(put(url(tenant)), solvency("OTHER", null, "-5")), amine)
                .andExpect(status().isBadRequest());

        assertThat(rows(buyer.getId())).isZero();
        assertThat(rows(tenant.getId())).isZero();
        assertThat(lines(buyer.getId(), ActivityType.FINANCE_UPDATED)).isEmpty();
        assertThat(lines(tenant.getId(), ActivityType.FINANCE_UPDATED)).isEmpty();
    }

    @Test
    void un_prospect_et_un_mandat_n_ont_ni_financement_ni_solvabilite() throws Exception {
        for (String caseType : List.of("CRM_LEAD", "CRM_MANDATE_SALE", "CRM_MANDATE_RENT")) {
            Dossier d = dossier(ORG, caseType, "agent-amine", "1700000");
            JsonNode state = state(amine, d);
            assertThat(state.get("kind").isNull()).isTrue();
            assertThat(state.get("canView").asBoolean()).isFalse();
            call(ORG, get(url(d)), amine).andExpect(status().isBadRequest());
            call(ORG, json(put(url(d)), financing(DOWN, null, null)), amine)
                    .andExpect(status().isBadRequest());
            call(ORG, delete(url(d)), amine).andExpect(status().isBadRequest());
            assertThat(rows(d.getId())).isZero();
        }
    }

    // ------------------------------------------------------------------ droits (R-CRM-17)

    @Test
    void seuls_l_agent_du_dossier_les_managers_et_l_administrateur_lisent_et_ecrivent()
            throws Exception {
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");
        call(ORG, json(put(url(tenant)), solvency("PERMANENT", OCCUPATION, INCOME)), amine)
                .andExpect(status().isOk());

        // Une collègue voit le dossier (aucune restriction « mes dossiers ») mais pas ses revenus.
        call(ORG, get("/api/v1/dossiers/" + tenant.getId()), salma).andExpect(status().isOk());
        // L'équipe Atlas, même avec les droits d'un administrateur, ne les lit pas non plus.
        RequestPostProcessor atlas = asUser(ORG, "equipe-atlas", "SUPER_ADMIN", "ADMIN");
        for (RequestPostProcessor outsider : List.of(salma, atlas)) {
            call(ORG, get(url(tenant)), outsider)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.detail").value(startsWith("FINANCE_RESTRICTED")));
            call(ORG, json(put(url(tenant)), solvency("OTHER", null, "1")), outsider)
                    .andExpect(status().isForbidden());
            call(ORG, delete(url(tenant)), outsider).andExpect(status().isForbidden());
            // L'état ne dit même pas si des données existent.
            JsonNode state = json(call(ORG, get(stateUrl(tenant)), outsider));
            assertThat(state.get("canView").asBoolean()).isFalse();
            assertThat(state.get("filled").asBoolean()).isFalse();
            assertThat(state.get("updatedAt").isNull()).isTrue();
            assertThat(state.get("updatedBy").isNull()).isTrue();
        }
        // Le comptable n'a aucune de ces routes.
        RequestPostProcessor accountant = asUser(ORG, "comptable-finance", "ACCOUNTANT");
        for (MockHttpServletRequestBuilder request :
                List.of(
                        get(stateUrl(tenant)),
                        get(url(tenant)),
                        json(put(url(tenant)), solvency("OTHER", null, "1")),
                        delete(url(tenant)))) {
            call(ORG, request, accountant).andExpect(status().isForbidden());
        }
        assertThat(read(amine, tenant).at("/solvency/monthlyNetIncome").decimalValue())
                .isEqualByComparingTo(INCOME);

        for (RequestPostProcessor allowed : List.of(manager, admin)) {
            assertThat(read(allowed, tenant).at("/solvency/occupation").asText())
                    .isEqualTo(OCCUPATION);
            assertThat(state(allowed, tenant).get("canView").asBoolean()).isTrue();
        }

        // Dossier à attribuer : pas d'agent du dossier, donc managers et administrateur seulement.
        Dossier unassigned = dossier(ORG, "CRM_LEAD_BUY", null, "1700000");
        call(ORG, get(url(unassigned)), amine).andExpect(status().isForbidden());
        call(ORG, json(put(url(unassigned)), financing(DOWN, null, null)), amine)
                .andExpect(status().isForbidden());
        call(ORG, json(put(url(unassigned)), financing(DOWN, null, null)), manager)
                .andExpect(status().isOk());

        // Le dossier change de main : l'ancien agent perd la lecture, le nouveau la gagne.
        Dossier moved = dossiers.findById(tenant.getId()).orElseThrow();
        moved.setAssignedTo("agent-salma");
        dossiers.saveAndFlush(moved);
        call(ORG, get(url(tenant)), amine).andExpect(status().isForbidden());
        assertThat(read(salma, tenant).at("/solvency/monthlyNetIncome").decimalValue())
                .isEqualByComparingTo(INCOME);
    }

    @Test
    void le_dossier_d_une_autre_agence_est_introuvable() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        call(ORG, json(put(url(buyer)), financing(DOWN, LOAN, "OBTAINED")), amine)
                .andExpect(status().isOk());
        RequestPostProcessor stranger = asUser(OTHER, "admin-autre", "ADMIN");

        call(OTHER, get(stateUrl(buyer)), stranger).andExpect(status().isNotFound());
        call(OTHER, get(url(buyer)), stranger).andExpect(status().isNotFound());
        call(OTHER, json(put(url(buyer)), financing("1", null, null)), stranger)
                .andExpect(status().isNotFound());
        call(OTHER, delete(url(buyer)), stranger).andExpect(status().isNotFound());

        assertThat(read(amine, buyer).at("/financing/downPayment").decimalValue())
                .isEqualByComparingTo(DOWN);
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_trouve_pas_celui_d_un_collegue() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        call(ORG, json(put(url(buyer)), financing(DOWN, LOAN, "OBTAINED")), amine)
                .andExpect(status().isOk());
        restrict(true);
        try {
            call(ORG, get(stateUrl(buyer)), salma).andExpect(status().isNotFound());
            call(ORG, get(url(buyer)), salma).andExpect(status().isNotFound());
            call(ORG, json(put(url(buyer)), financing("1", null, null)), salma)
                    .andExpect(status().isNotFound());
            call(ORG, delete(url(buyer)), salma).andExpect(status().isNotFound());
            assertThat(read(amine, buyer).at("/financing/downPayment").decimalValue())
                    .isEqualByComparingTo(DOWN);
        } finally {
            restrict(false);
        }
    }

    @Test
    void une_agence_en_lecture_seule_n_ecrit_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        agencies.moduleOn(READ_ONLY, Feature.MODULE_DOSSIER_FINANCE);
        Dossier buyer = dossier(READ_ONLY, "CRM_LEAD_BUY", "admin-ro", "1700000");
        call(READ_ONLY, json(put(url(buyer)), financing(DOWN, null, null)), reader)
                .andExpect(status().isOk());
        agencies.readOnly(READ_ONLY);
        try {
            call(READ_ONLY, json(put(url(buyer)), financing("1", null, null)), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.detail").value(startsWith("SUBSCRIPTION_READ_ONLY")));
            call(READ_ONLY, delete(url(buyer)), reader).andExpect(status().isPaymentRequired());
            call(READ_ONLY, json(put(SETTINGS), Map.of("effortThresholdPercent", 40)), reader)
                    .andExpect(status().isPaymentRequired());
            // La lecture reste possible, et reste tracée.
            call(READ_ONLY, get(url(buyer)), reader)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.financing.downPayment").value(Double.valueOf(DOWN)));
        } finally {
            agencies.active(READ_ONLY);
        }
    }

    @Test
    void module_coupe_aucune_route_ne_repond() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        call(ORG, json(put(url(buyer)), financing(DOWN, null, null)), amine)
                .andExpect(status().isOk());
        agencies.moduleOff(ORG, Feature.MODULE_DOSSIER_FINANCE);
        try {
            for (MockHttpServletRequestBuilder request :
                    List.of(
                            get(stateUrl(buyer)),
                            get(url(buyer)),
                            json(put(url(buyer)), financing("1", null, null)),
                            delete(url(buyer)),
                            get(SETTINGS),
                            json(put(SETTINGS), Map.of("effortThresholdPercent", 40)))) {
                call(ORG, request, admin)
                        .andExpect(status().isForbidden())
                        .andExpect(
                                jsonPath("$.detail")
                                        .value(
                                                org.hamcrest.Matchers.containsString(
                                                        "FEATURE_DISABLED")));
            }
            // Les données restent : rouvrir le module les retrouve.
            assertThat(rows(buyer.getId())).isEqualTo(1);
        } finally {
            agencies.moduleOn(ORG, Feature.MODULE_DOSSIER_FINANCE);
        }
    }

    // ------------------------------------------------------------------ rejeu, effacement

    @Test
    void rejouer_la_meme_saisie_n_ecrit_rien_de_plus() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        for (int i = 0; i < 3; i++) {
            // 431977 puis 431977.00 : la même valeur.
            call(
                            ORG,
                            json(
                                    put(url(buyer)),
                                    financing(i == 0 ? DOWN : DOWN + ".00", LOAN, "NONE")),
                            amine)
                    .andExpect(status().isOk());
        }
        assertThat(rows(buyer.getId())).isEqualTo(1);
        assertThat(lines(buyer.getId(), ActivityType.FINANCE_UPDATED)).hasSize(1);
        assertThat(events(buyer.getId(), AuditAction.CREATED)).hasSize(1);
        assertThat(events(buyer.getId(), AuditAction.UPDATED)).isEmpty();

        // Une vraie modification : une ligne de plus, et l'audit nomme le champ, pas sa valeur.
        call(ORG, json(put(url(buyer)), financing(DOWN, LOAN, "OBTAINED")), amine)
                .andExpect(status().isOk());
        assertThat(lines(buyer.getId(), ActivityType.FINANCE_UPDATED)).hasSize(2);
        List<AuditEventEntity> updates = events(buyer.getId(), AuditAction.UPDATED);
        assertThat(updates).hasSize(1);
        assertThat(updates.get(0).getDiff().get("fields")).isEqualTo(List.of("bankAgreement"));
        assertThat(updates.get(0).getDiff().toString()).doesNotContain(DOWN, LOAN, "OBTAINED");
    }

    @Test
    void effacer_retire_les_donnees_et_le_dit_dans_l_historique() throws Exception {
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");
        call(ORG, json(put(url(tenant)), solvency("PERMANENT", OCCUPATION, INCOME)), amine)
                .andExpect(status().isOk());

        call(ORG, delete(url(tenant)), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filled").value(false));
        call(ORG, delete(url(tenant)), amine).andExpect(status().isOk());

        assertThat(rows(tenant.getId())).isZero();
        assertThat(read(amine, tenant).get("filled").asBoolean()).isFalse();
        List<ActivityEntity> erased = lines(tenant.getId(), ActivityType.FINANCE_ERASED);
        assertThat(erased).hasSize(1);
        assertThat(erased.get(0).getContent()).endsWith("a effacé la solvabilité");
        assertThat(events(tenant.getId(), AuditAction.DELETED)).hasSize(1);

        // Tout vider revient à effacer.
        call(ORG, json(put(url(tenant)), solvency("RETIRED", null, INCOME)), amine)
                .andExpect(status().isOk());
        call(ORG, json(put(url(tenant)), new HashMap<>()), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filled").value(false));
        assertThat(rows(tenant.getId())).isZero();
        assertThat(lines(tenant.getId(), ActivityType.FINANCE_ERASED)).hasSize(2);
    }

    // ------------------------------------------------------------------ trace (R-CRM-18)

    @Test
    void chaque_lecture_des_montants_laisse_une_trace_l_etat_n_en_laisse_pas() throws Exception {
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");

        // Rien à lire : rien à tracer.
        read(amine, tenant);
        assertThat(events(tenant.getId(), AuditAction.VIEWED)).isEmpty();

        call(ORG, json(put(url(tenant)), solvency("PERMANENT", OCCUPATION, INCOME)), amine)
                .andExpect(status().isOk());
        state(amine, tenant);
        state(manager, tenant);
        assertThat(events(tenant.getId(), AuditAction.VIEWED)).isEmpty();

        read(amine, tenant);
        read(manager, tenant);
        read(manager, tenant);
        List<AuditEventEntity> views = events(tenant.getId(), AuditAction.VIEWED);
        assertThat(views).hasSize(3);
        assertThat(views)
                .extracting(AuditEventEntity::getUserId)
                .containsExactlyInAnyOrder("agent-amine", "manager-finance", "manager-finance");
        assertThat(views.get(0).getDiff().get("section")).isEqualTo("SOLVENCY");
        assertThat(views.toString()).doesNotContain(INCOME);

        // Un refus ne lit rien : pas de trace de lecture.
        call(ORG, get(url(tenant)), salma).andExpect(status().isForbidden());
        assertThat(events(tenant.getId(), AuditAction.VIEWED)).hasSize(3);
    }

    // ------------------------------------------------------------------ rien ne sort (R-CRM-19)

    @Test
    void les_montants_ne_sortent_ni_par_le_dossier_ni_par_l_export_ni_par_l_api_publique()
            throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine", "1700000");
        Dossier tenant = dossier(ORG, "CRM_LEAD_RENT", "agent-amine", "8000");
        call(ORG, json(put(url(buyer)), financing(DOWN, LOAN, "OBTAINED")), amine)
                .andExpect(status().isOk());
        call(ORG, json(put(url(tenant)), solvency("PERMANENT", OCCUPATION, INCOME)), amine)
                .andExpect(status().isOk());
        read(amine, buyer);
        read(amine, tenant);
        String ids = buyer.getId() + "," + tenant.getId();

        // Ce que lit toute l'agence : fiche, liste, résumé de la liste, historique, audit.
        for (Dossier d : List.of(buyer, tenant)) {
            clean(call(ORG, get("/api/v1/dossiers/" + d.getId()), admin));
            clean(call(ORG, get("/api/v1/activities").param("dossierId", "" + d.getId()), admin));
            clean(call(ORG, get("/api/v1/audit-events").param("dossierId", "" + d.getId()), admin));
        }
        clean(call(ORG, get("/api/v1/dossiers").param("size", "100"), admin));
        clean(call(ORG, get("/api/v1/dossiers/summaries").param("ids", ids), admin));

        // Export des données de l'agence, journal d'audit compris.
        fresh();
        String export = exports.collect(ORG, true, true).toString();
        assertThat(export).contains("Client CRM_LEAD_BUY");
        assertThat(export).doesNotContain(DOWN, LOAN, INCOME, OCCUPATION, "dossier_finance");

        // API publique : la clé d'une agence lit ses dossiers, jamais leur financement.
        String key =
                json(call(
                                        ORG,
                                        json(
                                                post("/api/v1/developer/api-keys"),
                                                Map.of("name", "Site de l'agence")),
                                        admin)
                                .andExpect(status().isOk()))
                        .get("plainTextKey")
                        .asText();
        fresh();
        clean(mockMvc.perform(get("/api/public/v1/dossiers").header("X-API-Key", key)));
        clean(
                mockMvc.perform(
                        get("/api/public/v1/dossiers/" + tenant.getId()).header("X-API-Key", key)));
    }

    /** La réponse est lue (200) et ne porte aucune des données financières du test. */
    private void clean(ResultActions response) throws Exception {
        String body =
                response.andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).isNotBlank();
        assertThat(body).doesNotContain(DOWN, LOAN, INCOME, OCCUPATION);
    }

    // ------------------------------------------------------------------ outils

    private static final String SETTINGS = "/api/v1/dossier-finance/settings";

    private static String url(Dossier d) {
        return "/api/v1/dossiers/" + d.getId() + "/finance";
    }

    private static String stateUrl(Dossier d) {
        return url(d) + "/state";
    }

    private JsonNode read(RequestPostProcessor user, Dossier d) throws Exception {
        return json(call(ORG, get(url(d)), user).andExpect(status().isOk()));
    }

    private JsonNode state(RequestPostProcessor user, Dossier d) throws Exception {
        return json(call(ORG, get(stateUrl(d)), user).andExpect(status().isOk()));
    }

    private static Map<String, Object> financing(String down, String loan, String agreement) {
        Map<String, Object> body = new HashMap<>();
        body.put("downPayment", down == null ? null : new java.math.BigDecimal(down));
        body.put("loanAmount", loan == null ? null : new java.math.BigDecimal(loan));
        body.put("bankAgreement", agreement);
        return body;
    }

    private static Map<String, Object> solvency(String status, String occupation, String income) {
        Map<String, Object> body = new HashMap<>();
        body.put("employmentStatus", status);
        body.put("occupation", occupation);
        body.put("monthlyNetIncome", income == null ? null : new java.math.BigDecimal(income));
        return body;
    }

    /** Dossier à la première étape de son type, avec le budget ou le loyer maximum du projet. */
    private Dossier dossier(String org, String caseType, String agent, String budgetMax) {
        DossierWorkflow workflow =
                DossierWorkflowCatalog.systemWorkflow(
                                DossierStatusCodes.effectiveCaseType(caseType))
                        .orElseThrow();
        String code = workflow.initialState();
        Dossier d =
                data.dossierBuilder()
                        .withOrgId(org)
                        .withLeadName("Client " + caseType)
                        .withCaseType(caseType)
                        .withStatus(
                                DossierStatusCodes.project(code, workflow.state(code).orElse(null)))
                        .persist();
        d.setStatusCode(code);
        d.setAssignedTo(agent);
        if (budgetMax != null) {
            d.setSearchCriteria(Map.of("budgetMax", new java.math.BigDecimal(budgetMax)));
        }
        return dossiers.save(d);
    }

    private long rows(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_finance WHERE dossier_id ="
                                                + " :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private List<ActivityEntity> lines(long id, ActivityType type) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :id AND a.type = :type",
                        ActivityEntity.class)
                .setParameter("id", id)
                .setParameter("type", type)
                .getResultList();
    }

    private List<AuditEventEntity> events(long id, AuditAction action) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM AuditEventEntity a WHERE a.entityType = :type AND"
                                + " a.entityId = :id AND a.action = :action ORDER BY a.id",
                        AuditEventEntity.class)
                .setParameter("type", AuditEntityType.DOSSIER)
                .setParameter("id", id)
                .setParameter("action", action)
                .getResultList();
    }

    private void restrict(boolean on) throws Exception {
        call(
                        ORG,
                        json(
                                put("/api/v1/team/settings"),
                                Map.of("restrictAgentsToOwnDossiers", on)),
                        admin)
                .andExpect(status().isOk());
        fresh();
    }

    private void fresh() {
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, Object body)
            throws Exception {
        return b.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(
                r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private ResultActions call(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
