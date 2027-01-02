package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.MandateOfferEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateOfferRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Fiche d'un dossier de mandat (SF-03 EX-CRM-055) : bien confié, mandat, diffusion. Critère
 * CA-CRM-20 côté serveur (pas d'annonce publiée : pas d'annonce d'appariement).
 *
 * <p>Route de lecture : ni abonnement en lecture seule (402), ni module à activer, ni rejeu.
 */
@BackendE2ETest
class DossierMandateSheetBackendE2ETest extends BaseBackendE2ETest {

    /** Agence propre au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-MANDATE-SHEET";

    private static final String OTHER = "ORG-MANDATE-SHEET-2";
    private static final String OWNER = "ORG-OWNER-SHEET";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private DossierRepository dossiers;
    @Autowired private AnnonceRepository annonces;
    @Autowired private PropertyRepository properties;
    @Autowired private MandateRepository mandates;
    @Autowired private MandateOfferRepository offers;
    @Autowired private EntityManager em;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-sheet", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        restrict(false);
    }

    @Test
    void un_mandat_signe_sur_atlas_montre_le_bien_ses_conditions_et_ses_offres() throws Exception {
        PropertyEntity villa = property();
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        MandateEntity m = mandate(villa.getId(), seller.getId(), MandateEntity.MANDATE_ACTIVE);
        offer(m, "8500000");

        JsonNode s = sheet(amine, seller.getId());

        assertThat(s.at("/property/title").asText()).isEqualTo("Villa Cap Spartel");
        assertThat(s.at("/property/category").asText()).isEqualTo("HOUSE");
        assertThat(s.at("/property/district").asText()).isEqualTo("Cap Spartel");
        assertThat(s.at("/property/address").asText()).isEqualTo("12 route du Cap");
        assertThat(s.at("/property/landTitleNumber").asText()).isEqualTo("TF 61/12345");
        assertThat(s.at("/property/price").decimalValue()).isEqualByComparingTo("8900000");
        assertThat(s.at("/mandate/origin").asText()).isEqualTo("ATLAS");
        assertThat(s.at("/mandate/mandateType").asText()).isEqualTo("EXCLUSIVE");
        assertThat(s.at("/mandate/durationMonths").asInt()).isEqualTo(3);
        assertThat(s.at("/mandate/status").asText()).isEqualTo("MANDATE_ACTIVE");
        assertThat(s.at("/mandate/endsAt").asText()).isNotBlank();
        assertThat(s.at("/mandate/commissionKind").asText()).isEqualTo("PERCENT");
        assertThat(s.at("/mandate/commissionValue").decimalValue()).isEqualByComparingTo("2.5");
        assertThat(s.at("/mandate/commissionPayer").asText()).isEqualTo("SELLER");
        assertThat(s.get("offers").asLong()).isEqualTo(1);
        // CA-CRM-20 : rien en ligne, donc pas d'annonce sur laquelle lire l'appariement.
        assertThat(s.get("listings").size()).isZero();
        assertThat(s.get("visits").asLong()).isZero();
        assertThat(s.get("matchAnnonceId").isNull()).isTrue();
    }

    @Test
    void les_annonces_du_bien_donnent_la_diffusion_et_l_annonce_d_appariement() throws Exception {
        PropertyEntity villa = property();
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        MandateEntity m = mandate(villa.getId(), seller.getId(), MandateEntity.MANDATE_ACTIVE);
        Annonce draft = annonce(ORG, "Villa, brouillon", AnnonceStatus.DRAFT, villa.getId(), m);
        Annonce online = annonce(ORG, "Villa vue mer", AnnonceStatus.PUBLISHED, villa.getId(), m);
        // L'annonce d'une autre agence pour le même bien (mandat simple) ne se lit pas ici.
        annonce(OTHER, "Villa, autre agence", AnnonceStatus.PUBLISHED, villa.getId(), null);
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        Dossier other = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        match(online.getId(), buyer.getId(), 501L);
        match(online.getId(), other.getId(), null);

        JsonNode s = sheet(amine, seller.getId());

        assertThat(s.get("listings").size()).isEqualTo(2);
        assertThat(s.at("/listings/0/id").asLong()).isEqualTo(draft.getId());
        assertThat(s.at("/listings/0/status").asText()).isEqualTo("DRAFT");
        assertThat(s.at("/listings/1/id").asLong()).isEqualTo(online.getId());
        assertThat(s.at("/listings/1/status").asText()).isEqualTo("PUBLISHED");
        assertThat(s.at("/listings/1/price").decimalValue()).isEqualByComparingTo("9200000");
        assertThat(s.get("matchAnnonceId").asLong()).isEqualTo(online.getId());
        // Une visite planifiée sur deux rapprochements.
        assertThat(s.get("visits").asLong()).isEqualTo(1);
    }

    @Test
    void une_fois_le_mandat_termine_l_adresse_et_le_titre_foncier_ne_sortent_plus()
            throws Exception {
        PropertyEntity villa = property();
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        mandate(villa.getId(), seller.getId(), MandateEntity.MANDATE_TERMINATED);

        JsonNode s = sheet(amine, seller.getId());

        // R-PROP-02 : le bien reste nommé, sans ce qui permet de le retrouver.
        assertThat(s.at("/property/title").asText()).isEqualTo("Villa Cap Spartel");
        assertThat(s.at("/property/address").isNull()).isTrue();
        assertThat(s.at("/property/landTitleNumber").isNull()).isTrue();
        assertThat(s.at("/mandate/status").asText()).isEqualTo("MANDATE_TERMINATED");
    }

    @Test
    void un_bien_confie_hors_atlas_dit_comment_il_l_a_ete() throws Exception {
        Annonce flat = annonce(ORG, "Appartement Iberia", AnnonceStatus.PUBLISHED, null, null);
        String url = "/api/v1/annonces/" + flat.getId() + "/entrustment";
        call(
                        ORG,
                        put(url).contentType(MediaType.APPLICATION_JSON)
                                .content("{\"origin\":\"PAPER\"}"),
                        amine)
                .andExpect(status().isOk());
        long id = json(call(ORG, get(url), amine)).get("dossierId").asLong();

        JsonNode s = sheet(amine, id);

        assertThat(s.at("/property/title").asText()).isEqualTo("Appartement Iberia");
        assertThat(s.at("/mandate/origin").asText()).isEqualTo("PAPER");
        assertThat(s.at("/mandate/mandateType").isNull()).isTrue();
        assertThat(s.get("listings").size()).isEqualTo(1);
        assertThat(s.get("matchAnnonceId").asLong()).isEqualTo(flat.getId());
        assertThat(s.get("offers").asLong()).isZero();

        // « Bien confié » montre le prix affiché aujourd'hui, comme la carte « Diffusion ».
        Annonce lowered = annonces.findById(flat.getId()).orElseThrow();
        lowered.setPrice(new BigDecimal("1050000"));
        annonces.saveAndFlush(lowered);
        s = sheet(amine, id);
        assertThat(s.at("/property/price").decimalValue()).isEqualByComparingTo("1050000");
        assertThat(s.at("/listings/0/price").decimalValue()).isEqualByComparingTo("1050000");
    }

    @Test
    void un_mandat_sans_bien_ni_annonce_rend_une_fiche_vide() throws Exception {
        Dossier seller = dossier(ORG, "CRM_MANDATE_RENT", "agent-amine");

        JsonNode s = sheet(amine, seller.getId());

        assertThat(s.get("property").isNull()).isTrue();
        assertThat(s.get("mandate").isNull()).isTrue();
        assertThat(s.get("listings").size()).isZero();
        assertThat(s.get("matchAnnonceId").isNull()).isTrue();
    }

    @Test
    void un_dossier_qui_n_est_pas_un_mandat_n_a_pas_de_fiche_de_mandat() throws Exception {
        Dossier buyer = dossier(ORG, "CRM_LEAD_BUY", "agent-amine");
        call(ORG, get(url(buyer.getId())), amine).andExpect(status().isConflict());
    }

    @Test
    void un_proprietaire_n_a_pas_acces_a_la_route() throws Exception {
        Dossier seller = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        call(ORG, get(url(seller.getId())), asUser(ORG, "owner-1", "OWNER"))
                .andExpect(status().isForbidden());
    }

    @Test
    void le_mandat_d_une_autre_agence_est_introuvable() throws Exception {
        PropertyEntity villa = property();
        Dossier theirs = dossier(OTHER, "CRM_MANDATE_SALE", "agent-autre");
        mandate(villa.getId(), theirs.getId(), MandateEntity.MANDATE_ACTIVE);
        call(ORG, get(url(theirs.getId())), admin).andExpect(status().isNotFound());
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_lit_pas_le_mandat_d_un_collegue() throws Exception {
        Dossier mine = dossier(ORG, "CRM_MANDATE_SALE", "agent-amine");
        Dossier hers = dossier(ORG, "CRM_MANDATE_SALE", "agent-salma");
        restrict(true);
        try {
            call(ORG, get(url(hers.getId())), amine).andExpect(status().isNotFound());
            call(ORG, get(url(mine.getId())), amine).andExpect(status().isOk());
        } finally {
            restrict(false);
        }
    }

    private static String url(long id) {
        return "/api/v1/dossiers/" + id + "/mandate-sheet";
    }

    private JsonNode sheet(RequestPostProcessor user, long id) throws Exception {
        return json(call(ORG, get(url(id)), user).andExpect(status().isOk()));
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

    private PropertyEntity property() {
        PropertyEntity villa = new PropertyEntity();
        villa.setOrgId(OWNER);
        villa.setTitle("Villa Cap Spartel");
        villa.setPropertyType("HOUSE");
        villa.setTransactionType("SALE");
        villa.setCity("Tanger");
        villa.setDistrict("Cap Spartel");
        villa.setAddress("12 route du Cap");
        villa.setLandTitleNumber("TF 61/12345");
        villa.setSurface(310.0);
        villa.setRooms(7);
        villa.setExpectedPrice(new BigDecimal("8900000"));
        villa.setCurrency("MAD");
        return properties.saveAndFlush(villa);
    }

    private MandateEntity mandate(Long propertyId, Long dossierId, String status) {
        LocalDateTime now = LocalDateTime.now();
        MandateEntity m = new MandateEntity();
        m.setOwnerOrgId(OWNER);
        m.setAgencyOrgId(dossiers.findById(dossierId).orElseThrow().getOrgId());
        m.setPropertyId(propertyId);
        m.setRequestId(dossierId);
        m.setProposalId(dossierId);
        m.setMandateType("EXCLUSIVE");
        m.setDurationMonths(3);
        m.setCommissionKind("PERCENT");
        m.setCommissionValue(new BigDecimal("2.5"));
        m.setCommissionPayer("SELLER");
        m.setStatus(status);
        m.setStartsAt(now);
        m.setEndsAt(now.plusMonths(3));
        m.setSignedAt(now);
        m.setDossierId(dossierId);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        return mandates.saveAndFlush(m);
    }

    private void offer(MandateEntity m, String amount) {
        LocalDateTime now = LocalDateTime.now();
        MandateOfferEntity o = new MandateOfferEntity();
        o.setMandateId(m.getId());
        o.setOwnerOrgId(m.getOwnerOrgId());
        o.setAgencyOrgId(m.getAgencyOrgId());
        o.setAmount(new BigDecimal(amount));
        o.setCurrency("MAD");
        o.setStatus(MandateOfferEntity.OFFER_PENDING);
        o.setCreatedAt(now);
        o.setUpdatedAt(now);
        offers.saveAndFlush(o);
    }

    private Annonce annonce(
            String org, String title, AnnonceStatus status, Long propertyId, MandateEntity m) {
        Annonce a =
                data.annonceBuilder()
                        .withOrgId(org)
                        .withTitle(title)
                        .withCategory("HOUSE")
                        .withType(AnnonceType.SALE)
                        .withSurface(310.0)
                        .withCity("Tanger")
                        .withPrice(new BigDecimal("9200000"))
                        .withCurrency("MAD")
                        .withStatus(status)
                        .persist();
        a.setPropertyId(propertyId);
        a.setMandateId(m == null ? null : m.getId());
        return annonces.save(a);
    }

    private void match(Long annonceId, Long dossierId, Long appointmentId) {
        AnnonceDossierMatch link = new AnnonceDossierMatch();
        link.setOrgId(ORG);
        link.setAnnonceId(annonceId);
        link.setDossierId(dossierId);
        link.setScore(80);
        link.setStatus("NEW");
        link.setVisitAppointmentId(appointmentId);
        em.persist(link);
        em.flush();
    }

    private void restrict(boolean on) throws Exception {
        call(
                        ORG,
                        put("/api/v1/team/settings")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of("restrictAgentsToOwnDossiers", on))),
                        admin)
                .andExpect(status().isOk());
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(
            String org, MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(b.header(TENANT_HEADER, org).with(user));
    }
}
