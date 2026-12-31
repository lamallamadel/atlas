package com.example.backend.pieces;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.repository.DossierRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Réglage par l'agence des pièces attendues d'un type (SF-03 EX-CRM-063, lot 6). Critère CA-CRM-26.
 *
 * <p>Pas de module à activer pour ces routes : le cas 403 FEATURE_DISABLED est sans objet. Le
 * réglage vaut pour toute l'agence : le cas de l'agent borné à ses dossiers est sans objet (un
 * agent ne règle rien, voir le 403).
 */
@BackendE2ETest
class DossierPieceRulesBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-PIECE-RULES";
    private static final String OTHER = "ORG-PIECE-RULES-2";
    private static final String READ_ONLY = "ORG-PIECE-RULES-RO";
    private static final String URL = "/api/v1/dossier-piece-rules";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;

    private RequestPostProcessor admin;
    private RequestPostProcessor agent;

    @BeforeEach
    void users() {
        admin = asUser(ORG, "admin-regles", "ADMIN");
        agent = asUser(ORG, "agent-amine", "AGENT");
    }

    @Test
    void sans_reglage_l_agence_suit_le_modele_d_atlas() throws Exception {
        JsonNode rules = rules(ORG, agent);
        assertThat(rules).hasSize(4);
        assertThat(rules.get(0).get("caseType").asText()).isEqualTo("CRM_LEAD_BUY");
        assertThat(rules.get(0).get("custom").asBoolean()).isFalse();
        assertThat(labels(rules.get(0)))
                .containsExactly(
                        "Pièce d'identité (CIN)",
                        "Accord de principe de la banque",
                        "Justificatif d'apport");
        assertThat(rules.get(0).at("/pieces/0/system").asBoolean()).isTrue();
        assertThat(rules.get(1).get("caseType").asText()).isEqualTo("CRM_LEAD_RENT");
        assertThat(rules.get(2).get("caseType").asText()).isEqualTo("CRM_MANDATE_SALE");
        assertThat(rules.get(3).get("caseType").asText()).isEqualTo("CRM_MANDATE_RENT");
    }

    @Test
    void l_administrateur_renomme_retire_ajoute_et_reordonne() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY");
        long proof = upload(buyer.getId(), "DOWN_PAYMENT_PROOF");
        long card = upload(buyer.getId(), "ID_CARD");

        // « Justificatif d'apport » retiré, « Accord » passé en tête et renommé, une pièce ajoutée.
        JsonNode saved =
                json(
                        replace(
                                        ORG,
                                        admin,
                                        "CRM_LEAD_BUY",
                                        item("BANK_AGREEMENT", "Accord de la banque"),
                                        item("ID_CARD", "Pièce d'identité (CIN)"),
                                        item(null, "Attestation de résidence"))
                                .andExpect(status().isOk()));
        assertThat(saved.get("custom").asBoolean()).isTrue();
        assertThat(labels(saved))
                .containsExactly(
                        "Accord de la banque",
                        "Pièce d'identité (CIN)",
                        "Attestation de résidence");
        String added = saved.at("/pieces/2/code").asText();
        assertThat(added).startsWith("AG_");
        assertThat(saved.at("/pieces/2/system").asBoolean()).isFalse();
        assertThat(saved.at("/pieces/0/system").asBoolean()).isTrue();

        // Relecture : la liste de l'agence, et celle des dossiers du type.
        JsonNode own = rules(ORG, agent).get(0);
        assertThat(own.get("custom").asBoolean()).isTrue();
        assertThat(labels(own))
                .containsExactly(
                        "Accord de la banque",
                        "Pièce d'identité (CIN)",
                        "Attestation de résidence");
        JsonNode pieces = pieces(buyer.getId());
        assertThat(pieces.get("total").asInt()).isEqualTo(3);
        assertThat(pieces.get("received").asInt()).isEqualTo(1);
        assertThat(pieces.at("/pieces/0/code").asText()).isEqualTo("BANK_AGREEMENT");
        assertThat(pieces.at("/pieces/0/label").asText()).isEqualTo("Accord de la banque");
        assertThat(pieces.at("/pieces/2/code").asText()).isEqualTo(added);
        // La pièce ajoutée se reçoit comme les autres.
        call(ORG, put("/api/v1/dossiers/" + buyer.getId() + "/pieces/" + added + "/seen"), agent)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(2));

        // La pièce retirée n'est plus comptée ; son document est gardé, rattachement compris.
        call(ORG, get("/api/v1/documents/" + proof), agent)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pieceCode").value("DOWN_PAYMENT_PROOF"));
        call(ORG, get("/api/v1/documents/" + card), agent).andExpect(status().isOk());

        // Les autres types gardent le modèle.
        assertThat(rules(ORG, agent).get(1).get("custom").asBoolean()).isFalse();
    }

    @Test
    void une_liste_rejouee_garde_les_memes_codes_sans_doublon() throws Exception {
        JsonNode first =
                json(
                        replace(
                                        ORG,
                                        admin,
                                        "CRM_LEAD_RENT",
                                        item("ID_CARD", "Pièce d'identité (CIN)"),
                                        item(null, "Caution d'un garant"))
                                .andExpect(status().isOk()));
        String added = first.at("/pieces/1/code").asText();

        replace(
                        ORG,
                        admin,
                        "CRM_LEAD_RENT",
                        item("ID_CARD", "Pièce d'identité (CIN)"),
                        item(added, "Caution d'un garant"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pieces.length()").value(2))
                .andExpect(jsonPath("$.pieces[1].code").value(added));
        assertThat(rows(ORG, "CRM_LEAD_RENT")).isEqualTo(2);
    }

    @Test
    void revenir_au_modele_efface_la_liste_de_l_agence() throws Exception {
        replace(ORG, admin, "CRM_MANDATE_RENT", item("LAND_TITLE", "Titre foncier"))
                .andExpect(status().isOk());
        assertThat(labels(rules(ORG, agent).get(3))).containsExactly("Titre foncier");

        call(ORG, delete(URL + "/CRM_MANDATE_RENT"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custom").value(false))
                .andExpect(jsonPath("$.pieces.length()").value(4));
        assertThat(rows(ORG, "CRM_MANDATE_RENT")).isZero();
        assertThat(rules(ORG, agent).get(3).get("custom").asBoolean()).isFalse();
        // Rejouée : rien à effacer, même réponse.
        call(ORG, delete(URL + "/CRM_MANDATE_RENT"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.custom").value(false));
    }

    @Test
    void une_liste_invalide_est_refusee_et_ne_change_rien() throws Exception {
        replace(ORG, admin, "CRM_LEAD_BUY").andExpect(status().isBadRequest());
        replace(ORG, admin, "CRM_LEAD_BUY", item("ID_CARD", "  "))
                .andExpect(status().isBadRequest());
        replace(
                        ORG,
                        admin,
                        "CRM_LEAD_BUY",
                        item("ID_CARD", "Pièce d'identité"),
                        item(null, "pièce d'identité"))
                .andExpect(status().isBadRequest());
        replace(ORG, admin, "CRM_LEAD_BUY", item("ID_CARD", "Recto"), item("ID_CARD", "Verso"))
                .andExpect(status().isBadRequest());
        // Code d'un autre type, code inventé.
        replace(ORG, admin, "CRM_LEAD_BUY", item("LAND_TITLE", "Titre foncier"))
                .andExpect(status().isBadRequest());
        replace(ORG, admin, "CRM_LEAD_BUY", item("AG_inconnu", "Autre"))
                .andExpect(status().isBadRequest());
        replace(ORG, admin, "CRM_LEAD_BUY", item(null, "x".repeat(121)))
                .andExpect(status().isBadRequest());
        List<Map<String, Object>> many = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            many.add(item(null, "Pièce " + i));
        }
        call(ORG, json(put(URL + "/CRM_LEAD_BUY"), Map.of("pieces", many)), admin)
                .andExpect(status().isBadRequest());
        // Un prospect et une demande de démo n'ont pas de pièces à régler.
        replace(ORG, admin, "CRM_LEAD", item(null, "Pièce d'identité"))
                .andExpect(status().isBadRequest());
        call(ORG, delete(URL + "/CRM_LEAD"), admin).andExpect(status().isBadRequest());

        assertThat(rows(ORG, "CRM_LEAD_BUY")).isZero();
        assertThat(rules(ORG, agent).get(0).get("custom").asBoolean()).isFalse();
    }

    @Test
    void seul_l_administrateur_regle_les_pieces() throws Exception {
        replace(ORG, agent, "CRM_LEAD_BUY", item("ID_CARD", "Pièce d'identité"))
                .andExpect(status().isForbidden());
        call(ORG, delete(URL + "/CRM_LEAD_BUY"), agent).andExpect(status().isForbidden());
        RequestPostProcessor owner = asUser(ORG, "owner-1", "OWNER");
        call(ORG, get(URL), owner).andExpect(status().isForbidden());
        replace(ORG, owner, "CRM_LEAD_BUY", item("ID_CARD", "Pièce d'identité"))
                .andExpect(status().isForbidden());
        assertThat(rows(ORG, "CRM_LEAD_BUY")).isZero();
    }

    @Test
    void le_reglage_d_une_agence_ne_touche_pas_les_autres() throws Exception {
        replace(ORG, admin, "CRM_LEAD_BUY", item("ID_CARD", "Carte nationale"))
                .andExpect(status().isOk());
        RequestPostProcessor stranger = asUser(OTHER, "admin-autre", "ADMIN");

        JsonNode theirs = rules(OTHER, stranger).get(0);
        assertThat(theirs.get("custom").asBoolean()).isFalse();
        assertThat(labels(theirs)).hasSize(3).doesNotContain("Carte nationale");
        // Revenir au modèle chez l'autre agence n'efface pas la liste de la première.
        call(OTHER, delete(URL + "/CRM_LEAD_BUY"), stranger).andExpect(status().isOk());
        assertThat(labels(rules(ORG, agent).get(0))).containsExactly("Carte nationale");
        // Un dossier de l'autre agence garde les trois pièces du modèle.
        Dossier other = dossier(OTHER, "CRM_LEAD_BUY");
        call(OTHER, get("/api/v1/dossiers/" + other.getId() + "/pieces"), stranger)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void une_agence_en_lecture_seule_ne_regle_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.readOnly(READ_ONLY);
        try {
            replace(READ_ONLY, reader, "CRM_LEAD_BUY", item("ID_CARD", "Carte nationale"))
                    .andExpect(status().isPaymentRequired())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(
                                            org.hamcrest.Matchers.startsWith(
                                                    "SUBSCRIPTION_READ_ONLY")));
            call(READ_ONLY, delete(URL + "/CRM_LEAD_BUY"), reader)
                    .andExpect(status().isPaymentRequired());
            assertThat(rules(READ_ONLY, reader).get(0).get("custom").asBoolean()).isFalse();
        } finally {
            agencies.active(READ_ONLY);
        }
        assertThat(rows(READ_ONLY, "CRM_LEAD_BUY")).isZero();
    }

    private static Map<String, Object> item(String code, String label) {
        Map<String, Object> item = new HashMap<>();
        item.put("code", code);
        item.put("label", label);
        return item;
    }

    @SafeVarargs
    private ResultActions replace(
            String org, RequestPostProcessor user, String caseType, Map<String, Object>... items)
            throws Exception {
        return call(org, json(put(URL + "/" + caseType), Map.of("pieces", List.of(items))), user);
    }

    private JsonNode rules(String org, RequestPostProcessor user) throws Exception {
        return json(call(org, get(URL), user).andExpect(status().isOk()));
    }

    private JsonNode pieces(long dossierId) throws Exception {
        return json(
                call(ORG, get("/api/v1/dossiers/" + dossierId + "/pieces"), agent)
                        .andExpect(status().isOk()));
    }

    private static List<String> labels(JsonNode rules) {
        List<String> labels = new ArrayList<>();
        rules.get("pieces").forEach(p -> labels.add(p.get("label").asText()));
        return labels;
    }

    private long rows(String org, String caseType) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_piece_rule"
                                                + " WHERE org_id = :org AND case_type = :type")
                                .setParameter("org", org)
                                .setParameter("type", caseType)
                                .getSingleResult())
                .longValue();
    }

    private long upload(long dossierId, String pieceCode) throws Exception {
        fresh();
        return json(mockMvc.perform(
                                multipart("/api/v1/documents/upload")
                                        .file(
                                                new MockMultipartFile(
                                                        "file",
                                                        "piece.pdf",
                                                        "application/pdf",
                                                        "%PDF-1.4 piece".getBytes()))
                                        .param("dossierId", String.valueOf(dossierId))
                                        .param("pieceCode", pieceCode)
                                        .header(TENANT_HEADER, ORG)
                                        .with(agent))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    /** Dossier à la première étape du workflow de son type. */
    private Dossier dossier(String org, String caseType) {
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
        return dossiers.save(d);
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
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
