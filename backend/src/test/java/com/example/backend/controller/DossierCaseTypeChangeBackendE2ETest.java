package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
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
 * Préciser le projet d'un dossier Prospect (SF-03 EX-CRM-057, décision D13). Critère CA-CRM-21.
 *
 * <p>Pas de module à activer pour cette route : le cas 403 FEATURE_DISABLED est sans objet.
 */
@BackendE2ETest
class DossierCaseTypeChangeBackendE2ETest extends BaseBackendE2ETest {

    /** Agences propres au test : le réglage « mes dossiers » ne déborde pas sur les autres. */
    private static final String ORG = "ORG-CASE-TYPE";

    private static final String OTHER = "ORG-CASE-TYPE-2";
    private static final String READ_ONLY = "ORG-CASE-TYPE-RO";

    @Autowired private EntityManager em;
    @Autowired private AgencyStates agencies;
    @Autowired private com.example.backend.repository.PartiePrenanteRepository parties;

    private RequestPostProcessor admin;
    private RequestPostProcessor amine;
    private RequestPostProcessor salma;

    @BeforeEach
    void users() throws Exception {
        admin = asUser(ORG, "admin-type", "ADMIN");
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        restrict(false);
    }

    @Test
    void un_prospect_precise_en_achat_garde_son_etape_et_son_numero() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000001");
        move(id, "CRM_QUALIFYING");

        specify(admin, id, "CRM_LEAD_BUY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.caseType").value("CRM_LEAD_BUY"))
                .andExpect(jsonPath("$.statusCode").value("CRM_QUALIFYING"));

        Dossier d = dossier(id);
        assertThat(d.getCaseType()).isEqualTo("CRM_LEAD_BUY");
        assertThat(d.getStatusCode()).isEqualTo("CRM_QUALIFYING");
        List<ActivityEntity> lines = typeLines(id);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getContent()).contains("Achat", "Prospect");
        assertThat(lines.get(0).getMetadata())
                .containsEntry("previousCaseType", "CRM_LEAD")
                .containsEntry("caseType", "CRM_LEAD_BUY");
        // Les passages suivants sont ceux d'un dossier d'achat : il avance comme avant.
        move(id, "CRM_QUALIFIED");
        deal(id).andExpect(jsonPath("$.kind").value("PURCHASE"));
    }

    @Test
    void un_prospect_qualifie_precise_en_location_voit_son_affaire_devenir_une_location()
            throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000002");
        move(id, "CRM_QUALIFYING");
        move(id, "CRM_QUALIFIED");
        // Qualifié sans projet : l'affaire est née comme un achat, par défaut.
        deal(id).andExpect(jsonPath("$.kind").value("PURCHASE"));
        Long opportunity = dossier(id).getOpportunityId();

        specify(admin, id, "CRM_LEAD_RENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.caseType").value("CRM_LEAD_RENT"))
                .andExpect(jsonPath("$.statusCode").value("CRM_QUALIFIED"));

        // La même affaire, corrigée : pas une seconde.
        assertThat(dossier(id).getOpportunityId()).isEqualTo(opportunity);
        deal(id).andExpect(jsonPath("$.kind").value("RENTAL"));
        // Le compte ouvert à la conclusion est donc celui d'un locataire (EX-CRM-022).
        move(id, "CRM_VISIT_PLANNED");
        move(id, "CRM_CLOSED_WON");
        JsonNode deal = json(deal(id));
        assertThat(deal.at("/accounts").size()).isEqualTo(1);
        assertThat(deal.at("/accounts/0/kind").asText()).isEqualTo("TENANCY");
    }

    @Test
    void un_acquereur_inscrit_devient_locataire_quand_le_dossier_devient_une_location()
            throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000011");
        move(id, "CRM_QUALIFYING");
        move(id, "CRM_QUALIFIED");
        party(id, "BUYER", "Salim", "Bennani", "0612000012");
        party(id, "NOTARY", "Maître", "Alaoui", "0612000013");

        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());

        // Le rôle en cours est celui d'un locataire ; l'ancien reste, daté et clos.
        assertThat(roles(id, true)).containsExactlyInAnyOrder("TENANT", "NOTARY");
        assertThat(roles(id, false)).containsExactly("BUYER");
        // La personne compte donc parmi les titulaires de la location.
        JsonNode people =
                json(
                        call(
                                        ORG,
                                        get("/api/v1/parties-prenantes")
                                                .param("dossierId", "" + id),
                                        admin)
                                .andExpect(status().isOk()));
        assertThat(people.findValuesAsText("role")).contains("TENANT").doesNotContain("BUYER");

        // Rejouer ne clôt pas un second rôle.
        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());
        assertThat(roles(id, true)).containsExactlyInAnyOrder("TENANT", "NOTARY");
        assertThat(roles(id, false)).containsExactly("BUYER");
    }

    @Test
    void un_locataire_inscrit_le_reste_quand_le_dossier_devient_un_achat() throws Exception {
        // Un achat peut porter le locataire en place : rien n'est corrigé dans ce sens.
        long id = create(ORG, admin, "CRM_LEAD", "0612000014");
        party(id, "TENANT", "Hind", "Tazi", "0612000015");

        specify(admin, id, "CRM_LEAD_BUY").andExpect(status().isOk());

        assertThat(roles(id, true)).containsExactly("TENANT");
        assertThat(roles(id, false)).isEmpty();
    }

    @Test
    void le_role_clos_avant_la_qualification_suit_la_personne_une_fois_le_dossier_qualifie()
            throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000016");
        // Le client lui-même, inscrit avant la qualification : il n'a pas encore de fiche contact.
        party(id, "BUYER", "Karim", "Bennani", "0612000016");
        assertThat(contactsOfRoles(id)).containsOnlyNulls();
        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());

        move(id, "CRM_QUALIFYING");
        move(id, "CRM_QUALIFIED");

        assertThat(roles(id, false)).containsExactly("BUYER");
        assertThat(contactsOfRoles(id)).hasSize(2).doesNotContainNull();
        // La fiche de la personne montre donc ses deux rôles, l'ancien et le nouveau.
        Long contact = ((Number) contactsOfRoles(id).get(0)).longValue();
        assertThat(parties.rolesOf(ORG, contact, null).stream().map(r -> String.valueOf(r[1])))
                .containsExactlyInAnyOrder("BUYER", "TENANT");
    }

    @Test
    void un_email_faux_s_efface_encore_apres_le_passage_en_location() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000017");
        move(id, "CRM_QUALIFYING");
        move(id, "CRM_QUALIFIED");
        party(id, "BUYER", "Salim", "Bennani", "0612000018");
        Object[] row =
                (Object[])
                        em.createNativeQuery(
                                        "SELECT id, contact_id FROM partie_prenante WHERE"
                                                + " dossier_id = :id")
                                .setParameter("id", id)
                                .getSingleResult();
        long partyId = ((Number) row[0]).longValue();
        Long contact = ((Number) row[1]).longValue();
        Map<String, Object> wrong =
                Map.of(
                        "firstName", "Salim",
                        "lastName", "Bennani",
                        "phone", "0612000018",
                        "email", "faux@example.ma");
        edit(partyId, "BUYER", wrong);
        assertThat(email(contact)).isEqualTo("faux@example.ma");
        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());

        edit(
                partyId,
                "TENANT",
                Map.of("firstName", "Salim", "lastName", "Bennani", "phone", "0612000018"));

        assertThat(email(contact)).isNull();

        // Une fiche qui a servi dans un autre dossier ne perd toujours rien.
        edit(partyId, "TENANT", wrong);
        long other = create(ORG, admin, "CRM_LEAD_RENT", "0612000019");
        call(
                        ORG,
                        json(
                                post("/api/v1/parties-prenantes"),
                                Map.of(
                                        "dossierId", other,
                                        "role", "TENANT",
                                        "contactId", contact)),
                        admin)
                .andExpect(status().isCreated());
        edit(
                partyId,
                "TENANT",
                Map.of("firstName", "Salim", "lastName", "Bennani", "phone", "0612000018"));
        assertThat(email(contact)).isEqualTo("faux@example.ma");
    }

    @Test
    void les_rapprochements_de_l_autre_projet_partent_sauf_ceux_qui_ont_une_histoire()
            throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000020");
        Long sale = match(id, AnnonceType.SALE, AnnonceDossierMatch.STATUS_NEW, false);
        Long seen = match(id, AnnonceType.SALE, AnnonceDossierMatch.STATUS_SEEN, false);
        Long pitched = match(id, AnnonceType.SALE, AnnonceDossierMatch.STATUS_SEEN, true);
        Long dismissed = match(id, AnnonceType.SALE, AnnonceDossierMatch.STATUS_DISMISSED, false);
        Long rent = match(id, AnnonceType.RENT, AnnonceDossierMatch.STATUS_NEW, false);

        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());

        fresh();
        List<Long> left =
                em.createQuery(
                                "SELECT m.id FROM AnnonceDossierMatch m WHERE m.dossierId = :id",
                                Long.class)
                        .setParameter("id", id)
                        .getResultList();
        assertThat(left)
                .containsExactlyInAnyOrder(pitched, dismissed, rent)
                .doesNotContain(sale, seen);
    }

    @Test
    void le_type_de_transaction_des_criteres_suit_le_type_choisi() throws Exception {
        long sale = create(ORG, admin, "CRM_LEAD", "0612000021");
        criteria(sale, List.of("SALE"));
        long both = create(ORG, admin, "CRM_LEAD", "0612000022");
        criteria(both, List.of("SALE", "RENT"));
        long silent = create(ORG, admin, "CRM_LEAD", "0612000023");
        criteria(silent, List.of());
        for (long id : List.of(sale, both, silent)) {
            specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());
        }

        assertThat(dossier(sale).getSearchCriteria())
                .containsEntry("transactionTypes", List.of("RENT"))
                .containsEntry("cities", List.of("Tanger"));
        assertThat(dossier(both).getSearchCriteria())
                .containsEntry("transactionTypes", List.of("RENT"));
        assertThat(dossier(silent).getSearchCriteria())
                .containsEntry("transactionTypes", List.of());
    }

    @Test
    void une_demande_rejouee_n_ecrit_pas_deux_lignes_dans_l_historique() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000003");
        specify(admin, id, "CRM_LEAD_RENT").andExpect(status().isOk());
        specify(admin, id, "CRM_LEAD_RENT")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.caseType").value("CRM_LEAD_RENT"));
        assertThat(typeLines(id)).hasSize(1);
    }

    @Test
    void un_type_absent_inconnu_ou_de_mandat_est_refuse_sans_rien_ecrire() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000004");
        for (String target :
                List.of(
                        "CRM_MANDATE_SALE",
                        "CRM_MANDATE_RENT",
                        "CRM_LEAD",
                        "CRM_LEAD_B2B_DEMO",
                        "X")) {
            specify(admin, id, target).andExpect(status().isBadRequest());
        }
        call(ORG, json(post(url(id)), Map.of()), admin).andExpect(status().isBadRequest());
        assertThat(dossier(id).getCaseType()).isEqualTo("CRM_LEAD");
        assertThat(typeLines(id)).isEmpty();
    }

    @Test
    void seul_un_prospect_ouvert_change_de_type() throws Exception {
        long buy = create(ORG, admin, "CRM_LEAD_BUY", "0612000005");
        specify(admin, buy, "CRM_LEAD_RENT").andExpect(status().isConflict());
        assertThat(dossier(buy).getCaseType()).isEqualTo("CRM_LEAD_BUY");

        long mandate = create(ORG, admin, "CRM_MANDATE_SALE", "0612000006");
        specify(admin, mandate, "CRM_LEAD_BUY").andExpect(status().isConflict());
        assertThat(dossier(mandate).getCaseType()).isEqualTo("CRM_MANDATE_SALE");

        long lost = create(ORG, admin, "CRM_LEAD", "0612000007");
        move(lost, "CRM_CLOSED_LOST");
        specify(admin, lost, "CRM_LEAD_BUY").andExpect(status().isConflict());
        assertThat(dossier(lost).getCaseType()).isEqualTo("CRM_LEAD");
        assertThat(typeLines(buy)).isEmpty();
        assertThat(typeLines(mandate)).isEmpty();
        assertThat(typeLines(lost)).isEmpty();
    }

    @Test
    void un_proprietaire_n_a_pas_acces_a_la_route() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000008");
        specify(asUser(ORG, "owner-1", "OWNER"), id, "CRM_LEAD_BUY")
                .andExpect(status().isForbidden());
        assertThat(dossier(id).getCaseType()).isEqualTo("CRM_LEAD");
    }

    @Test
    void le_dossier_d_une_autre_agence_est_introuvable() throws Exception {
        long id = create(ORG, admin, "CRM_LEAD", "0612000009");
        call(
                        OTHER,
                        json(post(url(id)), Map.of("caseType", "CRM_LEAD_BUY")),
                        asUser(OTHER, "admin-autre", "ADMIN"))
                .andExpect(status().isNotFound());
        assertThat(dossier(id).getCaseType()).isEqualTo("CRM_LEAD");
    }

    @Test
    void un_agent_borne_a_ses_dossiers_ne_precise_pas_celui_d_un_collegue() throws Exception {
        long mine = create(ORG, amine, "CRM_LEAD", "0612000010");
        long hers = create(ORG, salma, "CRM_LEAD", "0612000011");
        assign(mine, "agent-amine");
        assign(hers, "agent-salma");
        restrict(true);
        try {
            specify(amine, hers, "CRM_LEAD_BUY").andExpect(status().isNotFound());
            specify(amine, mine, "CRM_LEAD_BUY").andExpect(status().isOk());
        } finally {
            restrict(false);
        }
        assertThat(dossier(hers).getCaseType()).isEqualTo("CRM_LEAD");
        assertThat(dossier(mine).getCaseType()).isEqualTo("CRM_LEAD_BUY");
    }

    @Test
    void une_agence_en_lecture_seule_ne_precise_rien() throws Exception {
        RequestPostProcessor reader = asUser(READ_ONLY, "admin-ro", "ADMIN");
        agencies.active(READ_ONLY);
        long id = create(READ_ONLY, reader, "CRM_LEAD", "0612000012");
        agencies.readOnly(READ_ONLY);
        try {
            call(READ_ONLY, json(post(url(id)), Map.of("caseType", "CRM_LEAD_BUY")), reader)
                    .andExpect(status().isPaymentRequired())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(
                                            org.hamcrest.Matchers.startsWith(
                                                    "SUBSCRIPTION_READ_ONLY")));
        } finally {
            agencies.active(READ_ONLY);
        }
        assertThat(dossier(id).getCaseType()).isEqualTo("CRM_LEAD");
    }

    private void edit(long partyId, String role, Map<String, Object> person) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>(person);
        body.put("role", role);
        call(ORG, json(put("/api/v1/parties-prenantes/" + partyId), body), admin)
                .andExpect(status().isOk());
    }

    private String email(Long contactId) {
        fresh();
        return em.find(com.example.backend.people.ContactEntity.class, contactId).getEmail();
    }

    private List<?> contactsOfRoles(long id) {
        fresh();
        return em.createNativeQuery(
                        "SELECT contact_id FROM partie_prenante WHERE dossier_id = :id ORDER BY id")
                .setParameter("id", id)
                .getResultList();
    }

    private void criteria(long id, List<String> transactionTypes) {
        Dossier d = dossier(id);
        d.setSearchCriteria(
                Map.of("transactionTypes", transactionTypes, "cities", List.of("Tanger")));
        fresh();
    }

    private Long match(long dossierId, AnnonceType type, String status, boolean pitched) {
        Annonce a = new Annonce();
        a.setOrgId(ORG);
        a.setTitle("Appartement Iberia");
        a.setCity("Tanger");
        a.setType(type);
        a.setStatus(AnnonceStatus.PUBLISHED);
        a.setPrice(new java.math.BigDecimal("6500"));
        em.persist(a);
        AnnonceDossierMatch m = new AnnonceDossierMatch();
        m.setOrgId(ORG);
        m.setAnnonceId(a.getId());
        m.setDossierId(dossierId);
        m.setScore(90);
        m.setReasons(List.of());
        m.setAlerts(List.of());
        m.setStatus(status);
        if (pitched) {
            m.setPitchedAt(java.time.LocalDateTime.now());
        }
        em.persist(m);
        return m.getId();
    }

    private static String url(long id) {
        return "/api/v1/dossiers/" + id + "/case-type";
    }

    private ResultActions specify(RequestPostProcessor user, long id, String target)
            throws Exception {
        return call(ORG, json(post(url(id)), Map.of("caseType", target)), user);
    }

    private long create(String org, RequestPostProcessor user, String caseType, String phone)
            throws Exception {
        ResultActions created =
                call(
                                org,
                                json(
                                        post("/api/v1/dossiers"),
                                        Map.of(
                                                "leadName",
                                                "Karim Bennani",
                                                "leadPhone",
                                                phone,
                                                "caseType",
                                                caseType)),
                                user)
                        .andExpect(status().isCreated());
        return json(created).get("id").asLong();
    }

    private void move(long id, String code) throws Exception {
        boolean won = code.equals("CRM_CLOSED_WON");
        call(
                        ORG,
                        won
                                ? json(
                                        post("/api/v1/dossiers/" + id + "/sale"),
                                        Map.of(
                                                "finalPrice",
                                                6500,
                                                "closedOn",
                                                java.time.LocalDate.now().toString()))
                                : json(
                                        patch("/api/v1/dossiers/" + id + "/status"),
                                        code.equals("CRM_CLOSED_LOST")
                                                ? Map.of(
                                                        "statusCode",
                                                        code,
                                                        "lossReason",
                                                        "PRICE_TOO_HIGH")
                                                : Map.of("statusCode", code)),
                        admin)
                .andExpect(won ? status().isNoContent() : status().isOk());
    }

    private void assign(long id, String agent) {
        Dossier d = dossier(id);
        d.setAssignedTo(agent);
        em.merge(d);
        fresh();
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

    private void party(long id, String role, String firstName, String lastName, String phone)
            throws Exception {
        call(
                        ORG,
                        json(
                                post("/api/v1/parties-prenantes"),
                                Map.of(
                                        "dossierId",
                                        id,
                                        "role",
                                        role,
                                        "firstName",
                                        firstName,
                                        "lastName",
                                        lastName,
                                        "phone",
                                        phone)),
                        admin)
                .andExpect(status().isCreated());
    }

    /** Rôles du dossier : en cours, ou clos (gardés dans la table, que l'entité ne lit plus). */
    @SuppressWarnings("unchecked")
    private List<String> roles(long id, boolean current) {
        fresh();
        return em
                .createNativeQuery(
                        "SELECT role FROM partie_prenante WHERE dossier_id = :id AND ended_at IS "
                                + (current ? "NULL" : "NOT NULL")
                                + " ORDER BY id")
                .setParameter("id", id)
                .getResultList()
                .stream()
                .map(String::valueOf)
                .toList();
    }

    private ResultActions deal(long id) throws Exception {
        return call(ORG, get("/api/v1/dossiers/" + id + "/deal"), admin).andExpect(status().isOk());
    }

    /** Lignes « type du dossier » de l'historique. */
    private List<ActivityEntity> typeLines(long id) {
        fresh();
        return em.createQuery(
                        "SELECT a FROM ActivityEntity a WHERE a.dossier.id = :id AND a.type = :type",
                        ActivityEntity.class)
                .setParameter("id", id)
                .setParameter("type", ActivityType.CASE_TYPE_CHANGED)
                .getResultList();
    }

    private Dossier dossier(long id) {
        fresh();
        return em.find(Dossier.class, id);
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
