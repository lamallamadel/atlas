package com.example.backend.dossiermandate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.learning.PriceGapCalculator;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Prix et conditions d'un mandat (SF-03 EX-CRM-070 à 075, lot 8) : estimation de l'agence et place
 * du prix pour une vente, conditions de location lues et écrites sur l'annonce. Critères CA-CRM-33
 * à 38.
 *
 * <p>Aucun module à activer : la carte est ouverte à toutes les agences, comme la fiche du mandat.
 * Le cas « module coupé : 403 FEATURE_DISABLED » n'a donc pas d'objet ici.
 */
@BackendE2ETest
class DossierMandateTermsBackendE2ETest extends BaseBackendE2ETest {

    /** Agences propres au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-MANDATE-TERMS";

    private static final String OTHER = "ORG-MANDATE-TERMS-2";
    private static final String READ_ONLY = "ORG-MANDATE-TERMS-RO";
    private static final String OWNER = "ORG-OWNER-TERMS";

    /** Montants reconnaissables : aucune autre donnée du test ne les contient. */
    private static final String LOW = "2317000";

    private static final String HIGH = "2583000";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private AnnonceRepository annonces;
    @Autowired private PropertyRepository properties;
    @Autowired private MandateRepository mandates;
    @Autowired private PriceGapCalculator priceGaps;
    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-terms", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        restrict(false);
    }

    // ------------------------------------------------------------------ vente

    @Test
    void l_estimation_s_enregistre_et_situe_le_prix_affiche() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);

        JsonNode empty = read(amine, seller);
        assertThat(empty.get("kind").asText()).isEqualTo("SALE");
        assertThat(empty.get("price").decimalValue()).isEqualByComparingTo("2700000");
        assertThat(empty.get("priceSource").asText()).isEqualTo("LISTING");
        assertThat(empty.at("/pricing/estimateLow").isNull()).isTrue();
        assertThat(empty.at("/pricing/estimateSource").isNull()).isTrue();
        assertThat(empty.at("/pricing/position").isNull()).isTrue();
        assertThat(empty.get("conditions").isNull()).isTrue();

        JsonNode saved =
                json(
                        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine)
                                .andExpect(status().isOk()));
        assertThat(saved.at("/pricing/estimateSource").asText()).isEqualTo("DOSSIER");

        JsonNode p = read(amine, seller).get("pricing");
        assertThat(p.get("estimateLow").decimalValue()).isEqualByComparingTo(LOW);
        assertThat(p.get("estimateHigh").decimalValue()).isEqualByComparingTo(HIGH);
        // 2 700 000 / 2 583 000 = 104,53 % ; 117 000 / 2 583 000 = 4,53 %.
        assertThat(p.get("position").asText()).isEqualTo("ABOVE");
        assertThat(p.get("priceOnHighPercent").decimalValue()).isEqualByComparingTo("104.5");
        assertThat(p.get("gapPercent").decimalValue()).isEqualByComparingTo("4.5");
        assertThat(p.get("updatedBy").asText()).isNotBlank();
        assertThat(p.get("updatedAt").asText()).isNotBlank();

        // Historique : qui a changé quoi ; les montants se lisent sur la carte.
        List<ActivityEntity> lines = lines(seller.getId());
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).endsWith("a mis à jour l’estimation de l’agence");
        assertThat(lines.get(0).getContent()).doesNotContain(LOW, HIGH);
    }

    @Test
    void sans_annonce_le_prix_est_celui_qu_attend_le_proprietaire() throws Exception {
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        PropertyEntity villa = property("SALE", "2450000");
        mandate(villa.getId(), seller.getId(), null);
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());

        JsonNode t = read(amine, seller);
        assertThat(t.get("priceSource").asText()).isEqualTo("PROPERTY");
        assertThat(t.get("price").decimalValue()).isEqualByComparingTo("2450000");
        assertThat(t.get("listingId").isNull()).isTrue();
        assertThat(t.at("/pricing/position").asText()).isEqualTo("WITHIN");
        assertThat(t.at("/pricing/gapPercent").isNull()).isTrue();
        // Sans annonce, pas de repère du marché : la suggestion de prix ne se lève pas non plus.
        assertThat(t.at("/pricing/marketGap").isNull()).isTrue();

        // Ni bien ni annonce : rien à comparer, la route répond quand même.
        Dossier bare = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        JsonNode none = read(amine, bare);
        assertThat(none.get("price").isNull()).isTrue();
        assertThat(none.get("priceSource").isNull()).isTrue();
        assertThat(none.at("/pricing/position").isNull()).isTrue();
    }

    @Test
    void sans_estimation_saisie_celle_de_la_proposition_acceptee_sert_de_depart() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2400000", "2200000", "2500000");

        JsonNode proposed = read(amine, seller).get("pricing");
        assertThat(proposed.get("estimateSource").asText()).isEqualTo("PROPOSAL");
        assertThat(proposed.get("estimateLow").decimalValue()).isEqualByComparingTo("2200000");
        assertThat(proposed.get("estimateHigh").decimalValue()).isEqualByComparingTo("2500000");
        assertThat(proposed.get("position").asText()).isEqualTo("WITHIN");
        assertThat(proposed.get("updatedBy").isNull()).isTrue();
        assertThat(rows(seller.getId())).isZero();

        // L'agence revoit son estimation : celle du dossier prend le pas.
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());
        assertThat(read(amine, seller).at("/pricing/estimateSource").asText()).isEqualTo("DOSSIER");

        // Fourchette vidée : la ligne disparaît, la proposition revient.
        call(ORG, json(put(url(seller)), estimate(null, null)), amine).andExpect(status().isOk());
        assertThat(rows(seller.getId())).isZero();
        JsonNode back = read(amine, seller).get("pricing");
        assertThat(back.get("estimateSource").asText()).isEqualTo("PROPOSAL");
        assertThat(back.get("estimateHigh").decimalValue()).isEqualByComparingTo("2500000");
        assertThat(lines(seller.getId())).hasSize(2);
    }

    @Test
    void le_repere_du_marche_est_celui_de_la_suggestion_de_prix() throws Exception {
        String city = "Ville-Repère-Terms";
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Annonce listing =
                annonce(ORG, AnnonceType.SALE, AnnonceStatus.PUBLISHED, "1300000", city, null);
        seller.setAnnonceId(listing.getId());
        dossiers.saveAndFlush(seller);
        // Trois annonces comparables en ligne : 10 000, 10 000 et 12 000 MAD/m², médiane 10 000.
        for (String price : List.of("1000000", "1000000", "1200000")) {
            annonce(OTHER, AnnonceType.SALE, AnnonceStatus.PUBLISHED, price, city, null);
        }

        JsonNode p = read(amine, seller).get("pricing");

        // 13 000 MAD/m² contre 10 000 : 30 % au-dessus, au-delà du seuil de 15 %.
        assertThat(p.get("marketGap").asDouble()).isEqualTo(0.3);
        assertThat(p.get("marketWellAbove").asBoolean()).isTrue();
        // Le même chiffre que le calcul qui lève « Revoir le prix avec le vendeur » (R-CRM-20).
        fresh();
        Double suggestion =
                priceGaps.session().gap(annonces.findById(listing.getId()).orElseThrow());
        assertThat(Math.round(suggestion * 1000) / 1000.0).isEqualTo(p.get("marketGap").asDouble());

        // Sous trois comparables, aucun chiffre.
        Dossier alone = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Annonce lonely =
                annonce(
                        ORG,
                        AnnonceType.SALE,
                        AnnonceStatus.PUBLISHED,
                        "1300000",
                        "Ville-Sans-Repère-Terms",
                        null);
        alone.setAnnonceId(lonely.getId());
        dossiers.saveAndFlush(alone);
        JsonNode none = read(amine, alone).get("pricing");
        assertThat(none.get("marketGap").isNull()).isTrue();
        assertThat(none.get("marketWellAbove").asBoolean()).isFalse();
    }

    @Test
    void une_estimation_invalide_est_refusee_sans_rien_ecrire() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());

        Map<String, Object> rental = estimate(LOW, HIGH);
        rental.put("depositMonths", 2);
        for (Map<String, Object> body :
                List.of(
                        estimate(HIGH, LOW), // fourchette à l'envers
                        estimate(LOW, null), // une seule borne
                        estimate(null, HIGH),
                        estimate("0", HIGH),
                        estimate("-1", HIGH),
                        estimate(LOW, "99999999999999"),
                        rental)) { // conditions de location sur une vente
            call(ORG, json(put(url(seller)), body), amine).andExpect(status().isBadRequest());
        }
        call(ORG, put(url(seller)).contentType(MediaType.APPLICATION_JSON).content("{"), amine)
                .andExpect(status().isBadRequest());

        JsonNode p = read(amine, seller).get("pricing");
        assertThat(p.get("estimateLow").decimalValue()).isEqualByComparingTo(LOW);
        assertThat(p.get("estimateHigh").decimalValue()).isEqualByComparingTo(HIGH);
        assertThat(lines(seller.getId())).hasSize(1);
    }

    @Test
    void rejouer_la_meme_estimation_n_ecrit_rien_de_plus() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        for (int i = 0; i < 3; i++) {
            call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pricing.estimateSource").value("DOSSIER"));
        }
        // 2 317 000 et 2 317 000,00 sont la même estimation.
        call(ORG, json(put(url(seller)), estimate(LOW + ".00", HIGH + ".0")), amine)
                .andExpect(status().isOk());

        assertThat(rows(seller.getId())).isEqualTo(1);
        assertThat(lines(seller.getId())).hasSize(1);

        // Vider deux fois : une seule ligne d'historique de plus.
        for (int i = 0; i < 2; i++) {
            call(ORG, json(put(url(seller)), estimate(null, null)), amine)
                    .andExpect(status().isOk());
        }
        assertThat(rows(seller.getId())).isZero();
        assertThat(lines(seller.getId())).hasSize(2);
    }

    @Test
    void l_estimation_ne_sort_pas_de_la_carte() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());

        // Ni le dossier, ni sa fiche de mandat, ni la liste des dossiers ne la portent (R-CRM-21) ;
        // l'espace du propriétaire, les exports et l'API publique ne connaissent pas la table
        // (DossierMandateEstimateIsolationTest).
        for (String path :
                List.of(
                        "/api/v1/dossiers/" + seller.getId(),
                        "/api/v1/dossiers/" + seller.getId() + "/mandate-sheet",
                        "/api/v1/dossiers?size=50")) {
            String body =
                    call(ORG, get(path), amine)
                            .andExpect(status().isOk())
                            .andReturn()
                            .getResponse()
                            .getContentAsString(StandardCharsets.UTF_8);
            assertThat(body).as(path).doesNotContain(LOW, HIGH);
        }
    }

    // ------------------------------------------------------------------ location

    @Test
    void les_conditions_de_location_se_lisent_et_s_ecrivent_sur_l_annonce() throws Exception {
        Dossier landlord = dossier(ORG, "CRM_MANDATE_RENT", "agent-amine");
        Map<String, Object> rules = new HashMap<>();
        rules.put("petsAllowed", true);
        Annonce listing =
                annonce(ORG, AnnonceType.RENT, AnnonceStatus.PUBLISHED, "8500", "Tanger", rules);
        landlord.setAnnonceId(listing.getId());
        dossiers.saveAndFlush(landlord);

        JsonNode empty = read(amine, landlord);
        assertThat(empty.get("kind").asText()).isEqualTo("RENT");
        assertThat(empty.get("price").decimalValue()).isEqualByComparingTo("8500");
        assertThat(empty.get("pricing").isNull()).isTrue();
        assertThat(empty.at("/conditions/editable").asBoolean()).isTrue();
        assertThat(empty.at("/conditions/depositMonths").isNull()).isTrue();

        call(ORG, json(put(url(landlord)), conditions(450, false, 2, 12, "2027-02-01")), amine)
                .andExpect(status().isOk());

        JsonNode c = read(amine, landlord).get("conditions");
        assertThat(c.get("monthlyCharges").decimalValue()).isEqualByComparingTo("450");
        assertThat(c.get("chargesIncluded").asBoolean()).isFalse();
        assertThat(c.get("depositMonths").asInt()).isEqualTo(2);
        // Deux mois d'un loyer de 8 500 MAD.
        assertThat(c.get("depositAmount").decimalValue()).isEqualByComparingTo("17000");
        assertThat(c.get("minLeaseMonths").asInt()).isEqualTo(12);
        assertThat(c.get("availableFrom").asText()).isEqualTo("2027-02-01");

        // C'est l'annonce qui porte les conditions : une seule source (R-CRM-22). Ses autres
        // conditions ne bougent pas.
        fresh();
        Map<String, Object> stored =
                annonces.findById(listing.getId()).orElseThrow().getRulesJson();
        assertThat(stored)
                .containsEntry("petsAllowed", true)
                .containsEntry("depositMonths", 2)
                .containsEntry("minLeaseMonths", 12)
                .containsEntry("availableFrom", "2027-02-01");
        assertThat(rows(landlord.getId())).isZero();
        List<ActivityEntity> lines = lines(landlord.getId());
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).endsWith("a mis à jour les conditions de location");

        // Rejouée, la demande n'écrit rien de plus.
        call(ORG, json(put(url(landlord)), conditions(450, false, 2, 12, "2027-02-01")), amine)
                .andExpect(status().isOk());
        assertThat(lines(landlord.getId())).hasSize(1);

        // Hors bornes : refusé, rien ne change.
        for (Map<String, Object> body :
                List.of(
                        conditions(450, false, 40, 12, "2027-02-01"),
                        conditions(-5, false, 2, 12, "2027-02-01"),
                        conditions(450, false, 2, 0, "2027-02-01"),
                        conditions(450, false, 2, 12, "bientôt"))) {
            call(ORG, json(put(url(landlord)), body), amine)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.detail").value(startsWith("CONDITIONS_INVALID")));
        }
        Map<String, Object> sale = conditions(450, false, 2, 12, "2027-02-01");
        sale.put("estimateLow", new BigDecimal(LOW));
        call(ORG, json(put(url(landlord)), sale), amine).andExpect(status().isBadRequest());
        assertThat(read(amine, landlord).at("/conditions/depositMonths").asInt()).isEqualTo(2);
        assertThat(lines(landlord.getId())).hasSize(1);

        // Tout vider : « non précisé », et les autres conditions de l'annonce restent.
        call(ORG, json(put(url(landlord)), conditions(null, null, null, null, null)), amine)
                .andExpect(status().isOk());
        fresh();
        assertThat(annonces.findById(listing.getId()).orElseThrow().getRulesJson())
                .containsOnlyKeys("petsAllowed");
        assertThat(read(amine, landlord).at("/conditions/depositAmount").isNull()).isTrue();
    }

    @Test
    void sans_annonce_de_location_les_conditions_ne_se_saisissent_pas() throws Exception {
        Dossier landlord = dossier(ORG, "CRM_MANDATE_RENT", "agent-amine");

        JsonNode t = read(amine, landlord);
        assertThat(t.at("/conditions/editable").asBoolean()).isFalse();
        assertThat(t.get("listingId").isNull()).isTrue();
        call(ORG, json(put(url(landlord)), conditions(450, false, 2, 12, null)), amine)
                .andExpect(status().isConflict());

        // Annonce archivée : elle se lit encore, elle ne se modifie plus.
        Map<String, Object> rules = new HashMap<>();
        rules.put("depositMonths", 1);
        Annonce old =
                annonce(ORG, AnnonceType.RENT, AnnonceStatus.ARCHIVED, "8500", "Tanger", rules);
        landlord.setAnnonceId(old.getId());
        dossiers.saveAndFlush(landlord);
        JsonNode archived = read(amine, landlord).get("conditions");
        assertThat(archived.get("editable").asBoolean()).isFalse();
        assertThat(archived.get("depositMonths").asInt()).isEqualTo(1);
        call(ORG, json(put(url(landlord)), conditions(450, false, 2, 12, null)), amine)
                .andExpect(status().isConflict());
        fresh();
        assertThat(annonces.findById(old.getId()).orElseThrow().getRulesJson())
                .containsEntry("depositMonths", 1)
                .doesNotContainKey("monthlyCharges");
        assertThat(lines(landlord.getId())).isEmpty();
    }

    // ------------------------------------------------------------------ droits et périmètre

    @Test
    void un_dossier_qui_n_est_pas_un_mandat_n_a_ni_prix_ni_conditions() throws Exception {
        for (String caseType : List.of("CRM_LEAD", "CRM_LEAD_BUY", "CRM_LEAD_RENT")) {
            Dossier d = dossier(ORG, caseType, "agent-amine");
            call(ORG, get(url(d)), amine).andExpect(status().isConflict());
            call(ORG, json(put(url(d)), estimate(LOW, HIGH)), amine)
                    .andExpect(status().isConflict());
            assertThat(rows(d.getId())).isZero();
        }
    }

    @Test
    void un_role_sans_acces_aux_dossiers_est_refuse() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        RequestPostProcessor accountant = asUser(ORG, "comptable-terms", "ACCOUNTANT");

        call(ORG, get(url(seller)), accountant).andExpect(status().isForbidden());
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), accountant)
                .andExpect(status().isForbidden());
        assertThat(rows(seller.getId())).isZero();
    }

    @Test
    void le_dossier_d_une_autre_agence_est_introuvable() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());
        RequestPostProcessor stranger = asUser(OTHER, "admin-autre", "ADMIN");

        call(OTHER, get(url(seller)), stranger).andExpect(status().isNotFound());
        call(OTHER, json(put(url(seller)), estimate("1", "2")), stranger)
                .andExpect(status().isNotFound());

        assertThat(read(amine, seller).at("/pricing/estimateLow").decimalValue())
                .isEqualByComparingTo(LOW);
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_trouve_pas_celui_d_un_collegue() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());
        restrict(true);
        try {
            call(ORG, get(url(seller)), salma).andExpect(status().isNotFound());
            call(ORG, json(put(url(seller)), estimate("1", "2")), salma)
                    .andExpect(status().isNotFound());
            assertThat(read(amine, seller).at("/pricing/estimateLow").decimalValue())
                    .isEqualByComparingTo(LOW);
        } finally {
            restrict(false);
        }
    }

    @Test
    void une_agence_en_lecture_seule_n_ecrit_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        Dossier seller = saleMandate(READ_ONLY, "admin-ro", "2700000", null, null);
        call(READ_ONLY, json(put(url(seller)), estimate(LOW, HIGH)), reader)
                .andExpect(status().isOk());
        agencies.readOnly(READ_ONLY);
        try {
            call(READ_ONLY, json(put(url(seller)), estimate("1", "2")), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.detail").value(startsWith("SUBSCRIPTION_READ_ONLY")));
            // La lecture reste possible.
            call(READ_ONLY, get(url(seller)), reader)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pricing.estimateLow").value(Double.valueOf(LOW)));
        } finally {
            agencies.active(READ_ONLY);
        }
    }

    // ------------------------------------------------------------------ honoraires

    @Test
    void CA_CRM_48_les_honoraires_d_un_mandat_papier_s_enregistrent_et_se_relisent()
            throws Exception {
        Dossier paper = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");

        JsonNode empty = read(amine, paper).get("fees");
        assertThat(empty.get("editable").asBoolean()).isTrue();
        assertThat(empty.get("source").isNull()).isTrue();
        assertThat(empty.get("commissionKind").isNull()).isTrue();

        call(ORG, json(put(url(paper)), fees("PERCENT", "2.5", "SELLER")), amine)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fees.source").value("DOSSIER"));

        JsonNode f = read(amine, paper).get("fees");
        assertThat(f.get("commissionKind").asText()).isEqualTo("PERCENT");
        assertThat(f.get("commissionValue").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(f.get("commissionPayer").asText()).isEqualTo("SELLER");
        assertThat(f.get("source").asText()).isEqualTo("DOSSIER");
        assertThat(f.get("editable").asBoolean()).isTrue();
        assertThat(f.get("updatedBy").asText()).isNotBlank();
        assertThat(f.get("updatedAt").asText()).isNotBlank();

        List<ActivityEntity> lines = lines(paper.getId());
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).endsWith("a mis à jour les honoraires du mandat");
        assertThat(lines.get(0).getContent()).doesNotContain("2.5", "2,5");

        // Honoraires et estimation dans la même demande : une ligne d'historique par section.
        Map<String, Object> both = fees("FLAT", "60000", "SHARED");
        both.putAll(estimate(LOW, HIGH));
        call(ORG, json(put(url(paper)), both), amine).andExpect(status().isOk());
        JsonNode t = read(amine, paper);
        assertThat(t.at("/fees/commissionKind").asText()).isEqualTo("FLAT");
        assertThat(t.at("/fees/commissionValue").decimalValue()).isEqualByComparingTo("60000");
        assertThat(t.at("/fees/commissionPayer").asText()).isEqualTo("SHARED");
        assertThat(t.at("/pricing/estimateLow").decimalValue()).isEqualByComparingTo(LOW);
        assertThat(feeRows(paper.getId())).isEqualTo(1);
        assertThat(lines(paper.getId())).hasSize(3);
    }

    @Test
    void les_honoraires_d_un_mandat_signe_sur_atlas_se_lisent_sans_se_modifier() throws Exception {
        Dossier seller = saleMandate(ORG, "agent-amine", "2700000", null, null);

        JsonNode f = read(amine, seller).get("fees");
        assertThat(f.get("source").asText()).isEqualTo("MANDATE");
        assertThat(f.get("editable").asBoolean()).isFalse();
        assertThat(f.get("commissionKind").asText()).isEqualTo("PERCENT");
        assertThat(f.get("commissionValue").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(f.get("commissionPayer").asText()).isEqualTo("SELLER");

        // Refusés, et l'estimation envoyée avec eux n'est pas écrite non plus.
        Map<String, Object> both = fees("FLAT", "60000", "BUYER");
        both.putAll(estimate(LOW, HIGH));
        call(ORG, json(put(url(seller)), both), amine).andExpect(status().isConflict());
        assertThat(feeRows(seller.getId())).isZero();
        assertThat(rows(seller.getId())).isZero();
        assertThat(lines(seller.getId())).isEmpty();
        assertThat(read(amine, seller).at("/fees/commissionKind").asText()).isEqualTo("PERCENT");

        // L'estimation seule s'enregistre toujours.
        call(ORG, json(put(url(seller)), estimate(LOW, HIGH)), amine).andExpect(status().isOk());
    }

    @Test
    void des_honoraires_invalides_sont_refuses_sans_rien_ecrire() throws Exception {
        Dossier paper = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        call(ORG, json(put(url(paper)), fees("PERCENT", "2.5", "SELLER")), amine)
                .andExpect(status().isOk());

        Map<String, Object> withEstimate = fees("PERCENT", "11", "SELLER");
        withEstimate.putAll(estimate(LOW, HIGH));
        for (Map<String, Object> body :
                List.of(
                        fees("PERCENT", "10.01", "SELLER"), // plus de 10 %
                        fees("PERCENT", "0", "SELLER"),
                        fees("FLAT", "-1", "SELLER"),
                        fees("HOURLY", "3", "SELLER"),
                        fees("PERCENT", "3", "NOTARY"),
                        fees("PERCENT", "3", null), // honoraires incomplets
                        fees("PERCENT", null, "SELLER"),
                        fees(null, "3", "SELLER"),
                        withEstimate)) { // l'estimation valide n'est pas écrite non plus
            call(ORG, json(put(url(paper)), body), amine).andExpect(status().isBadRequest());
        }

        JsonNode t = read(amine, paper);
        assertThat(t.at("/fees/commissionValue").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(t.at("/pricing/estimateLow").isNull()).isTrue();
        assertThat(feeRows(paper.getId())).isEqualTo(1);
        assertThat(lines(paper.getId())).hasSize(1);

        // Un mandat de location n'a pas de net vendeur : ses honoraires ne se saisissent pas ici.
        Dossier landlord = dossier(ORG, "CRM_MANDATE_RENT", "agent-amine");
        call(ORG, json(put(url(landlord)), fees("PERCENT", "2.5", "SELLER")), amine)
                .andExpect(status().isBadRequest());
        assertThat(feeRows(landlord.getId())).isZero();
        assertThat(read(amine, landlord).get("fees").isNull()).isTrue();
    }

    @Test
    void rejouer_les_memes_honoraires_n_ecrit_rien_de_plus() throws Exception {
        Dossier paper = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        for (int i = 0; i < 3; i++) {
            call(ORG, json(put(url(paper)), fees("PERCENT", "2.5", "SELLER")), amine)
                    .andExpect(status().isOk());
        }
        // 2,5 et 2,50 sont les mêmes honoraires ; la casse ne compte pas.
        call(ORG, json(put(url(paper)), fees("percent", "2.50", "seller")), amine)
                .andExpect(status().isOk());
        assertThat(feeRows(paper.getId())).isEqualTo(1);
        assertThat(lines(paper.getId())).hasSize(1);

        // Les retirer deux fois : une seule ligne d'historique de plus.
        for (int i = 0; i < 2; i++) {
            call(ORG, json(put(url(paper)), fees(null, null, null)), amine)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fees.source").doesNotExist());
        }
        assertThat(feeRows(paper.getId())).isZero();
        assertThat(lines(paper.getId())).hasSize(2);
    }

    @Test
    void les_honoraires_suivent_les_droits_du_dossier() throws Exception {
        Dossier paper = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        call(ORG, json(put(url(paper)), fees("PERCENT", "2.5", "SELLER")), amine)
                .andExpect(status().isOk());
        Map<String, Object> other = fees("FLAT", "1000", "BUYER");

        // Rôle sans accès aux dossiers : 403.
        call(ORG, json(put(url(paper)), other), asUser(ORG, "comptable-terms", "ACCOUNTANT"))
                .andExpect(status().isForbidden());
        // Autre agence : 404.
        call(OTHER, json(put(url(paper)), other), asUser(OTHER, "admin-autre", "ADMIN"))
                .andExpect(status().isNotFound());
        // Agent borné à ses dossiers : 404 sur celui d'un collègue.
        restrict(true);
        try {
            call(ORG, json(put(url(paper)), other), salma).andExpect(status().isNotFound());
        } finally {
            restrict(false);
        }
        // Dossier qui n'est pas un mandat : 409, rien d'écrit.
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        call(ORG, json(put(url(buyer)), other), amine).andExpect(status().isConflict());
        assertThat(feeRows(buyer.getId())).isZero();

        JsonNode f = read(amine, paper).get("fees");
        assertThat(f.get("commissionKind").asText()).isEqualTo("PERCENT");
        assertThat(f.get("commissionValue").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(lines(paper.getId())).hasSize(1);
        // Module coupé : sans objet, la carte est ouverte à toutes les agences.
    }

    @Test
    void une_agence_en_lecture_seule_ne_saisit_pas_d_honoraires() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        Dossier paper = dossier(READ_ONLY, "CRM_MANDATE_SALE", "admin-ro");
        agencies.readOnly(READ_ONLY);
        try {
            call(READ_ONLY, json(put(url(paper)), fees("PERCENT", "2.5", "SELLER")), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(jsonPath("$.detail").value(startsWith("SUBSCRIPTION_READ_ONLY")));
            assertThat(feeRows(paper.getId())).isZero();
        } finally {
            agencies.active(READ_ONLY);
        }
    }

    // ------------------------------------------------------------------ outils

    private static Map<String, Object> fees(String kind, String value, String payer) {
        Map<String, Object> body = new HashMap<>();
        body.put("commissionKind", kind);
        body.put("commissionValue", value == null ? null : new BigDecimal(value));
        body.put("commissionPayer", payer);
        return body;
    }

    private long feeRows(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_mandate_fee WHERE"
                                                + " dossier_id = :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private static String url(Dossier d) {
        return "/api/v1/dossiers/" + d.getId() + "/mandate-terms";
    }

    private JsonNode read(RequestPostProcessor user, Dossier d) throws Exception {
        return json(call(d.getOrgId(), get(url(d)), user).andExpect(status().isOk()));
    }

    private static Map<String, Object> estimate(String low, String high) {
        Map<String, Object> body = new HashMap<>();
        body.put("estimateLow", low == null ? null : new BigDecimal(low));
        body.put("estimateHigh", high == null ? null : new BigDecimal(high));
        return body;
    }

    private static Map<String, Object> conditions(
            Integer charges, Boolean included, Integer deposit, Integer lease, String from) {
        Map<String, Object> body = new HashMap<>();
        body.put("monthlyCharges", charges);
        body.put("chargesIncluded", included);
        body.put("depositMonths", deposit);
        body.put("minLeaseMonths", lease);
        body.put("availableFrom", from);
        return body;
    }

    /**
     * Mandat de vente signé sur Atlas, avec son bien et une annonce en ligne au prix donné. Avec
     * une estimation, la proposition acceptée par le propriétaire la porte.
     */
    private Dossier saleMandate(
            String org, String agent, String price, String proposedLow, String proposedHigh) {
        Dossier d = dossier(org, "CRM_MANDATE_SALE", agent);
        PropertyEntity villa = property("SALE", "2450000");
        Long proposalId =
                proposedLow == null ? null : proposal(org, villa, proposedLow, proposedHigh);
        MandateEntity m = mandate(villa.getId(), d.getId(), proposalId);
        Annonce a = annonce(org, AnnonceType.SALE, AnnonceStatus.PUBLISHED, price, "Tanger", null);
        a.setPropertyId(villa.getId());
        a.setMandateId(m.getId());
        annonces.saveAndFlush(a);
        return d;
    }

    /** Dossier à la première étape du workflow de son type. */
    private Dossier dossier(String org, String caseType, String agent) {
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
        return dossiers.save(d);
    }

    private PropertyEntity property(String transaction, String expectedPrice) {
        PropertyEntity villa = new PropertyEntity();
        villa.setOrgId(OWNER);
        villa.setTitle("Villa Cap Spartel");
        villa.setPropertyType("HOUSE");
        villa.setTransactionType(transaction);
        villa.setCity("Tanger");
        villa.setDistrict("Cap Spartel");
        villa.setSurface(100.0);
        villa.setExpectedPrice(new BigDecimal(expectedPrice));
        villa.setCurrency("MAD");
        return properties.saveAndFlush(villa);
    }

    private MandateEntity mandate(Long propertyId, Long dossierId, Long proposalId) {
        LocalDateTime now = LocalDateTime.now();
        MandateEntity m = new MandateEntity();
        m.setOwnerOrgId(OWNER);
        m.setAgencyOrgId(dossiers.findById(dossierId).orElseThrow().getOrgId());
        m.setPropertyId(propertyId);
        m.setRequestId(dossierId);
        m.setProposalId(proposalId == null ? dossierId + 900_000 : proposalId);
        m.setMandateType("EXCLUSIVE");
        m.setDurationMonths(3);
        m.setCommissionKind("PERCENT");
        m.setCommissionValue(new BigDecimal("2.5"));
        m.setCommissionPayer("SELLER");
        m.setStatus(MandateEntity.MANDATE_ACTIVE);
        m.setStartsAt(now);
        m.setEndsAt(now.plusMonths(3));
        m.setSignedAt(now);
        m.setDossierId(dossierId);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        return mandates.saveAndFlush(m);
    }

    /** Demande du propriétaire et proposition acceptée de l'agence, avec son estimation. */
    private Long proposal(String org, PropertyEntity p, String low, String high) {
        LocalDateTime now = LocalDateTime.now();
        em.createNativeQuery(
                        "INSERT INTO mandate_request (owner_org_id, property_id, visibility,"
                                + " objective, city, mandate_types, status, max_proposals,"
                                + " created_at, updated_at) VALUES (:owner, :property,"
                                + " 'MREQ_OPEN_MARKET', 'SALE', 'Tanger', 'EXCLUSIVE',"
                                + " 'MREQ_AWARDED', 5, :now, :now)")
                .setParameter("owner", OWNER)
                .setParameter("property", p.getId())
                .setParameter("now", now)
                .executeUpdate();
        Long requestId =
                ((Number)
                                em.createNativeQuery(
                                                "SELECT MAX(id) FROM mandate_request WHERE"
                                                        + " property_id = :property")
                                        .setParameter("property", p.getId())
                                        .getSingleResult())
                        .longValue();
        em.createNativeQuery(
                        "INSERT INTO mandate_proposal (request_id, agency_org_id, agent_user_id,"
                                + " mandate_type, duration_months, commission_kind,"
                                + " commission_value, commission_payer, estimate_min,"
                                + " estimate_max, status, created_at, updated_at) VALUES"
                                + " (:request, :org, 'agent-amine', 'EXCLUSIVE', 3, 'PERCENT', 2.5,"
                                + " 'SELLER', :low, :high, 'MPROP_ACCEPTED', :now, :now)")
                .setParameter("request", requestId)
                .setParameter("org", org)
                .setParameter("low", new BigDecimal(low))
                .setParameter("high", new BigDecimal(high))
                .setParameter("now", now)
                .executeUpdate();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT id FROM mandate_proposal WHERE request_id ="
                                                + " :request")
                                .setParameter("request", requestId)
                                .getSingleResult())
                .longValue();
    }

    /** Annonce de 100 m² : le prix au m² se lit d'un coup d'œil. */
    private Annonce annonce(
            String org,
            AnnonceType type,
            AnnonceStatus status,
            String price,
            String city,
            Map<String, Object> rules) {
        Annonce a =
                data.annonceBuilder()
                        .withOrgId(org)
                        .withTitle("Bien " + type + " " + price)
                        .withCategory("HOUSE")
                        .withType(type)
                        .withSurface(100.0)
                        .withCity(city)
                        .withPrice(new BigDecimal(price))
                        .withCurrency("MAD")
                        .withStatus(status)
                        .persist();
        a.setRulesJson(rules);
        return annonces.saveAndFlush(a);
    }

    private long rows(long dossierId) {
        fresh();
        return ((Number)
                        em.createNativeQuery(
                                        "SELECT COUNT(*) FROM dossier_mandate_estimate WHERE"
                                                + " dossier_id = :id")
                                .setParameter("id", dossierId)
                                .getSingleResult())
                .longValue();
    }

    private List<ActivityEntity> lines(long id) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :id AND a.type = :type",
                        ActivityEntity.class)
                .setParameter("id", id)
                .setParameter("type", ActivityType.MANDATE_TERMS_UPDATED)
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
