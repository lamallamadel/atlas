package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.TaskPriority;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.service.DossierSummaryService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.workflow.DossierStatusCodes;
import com.example.backend.workflow.DossierWorkflow;
import com.example.backend.workflow.DossierWorkflowCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hibernate.Session;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Résumé par type des dossiers d'une page (SF-03 EX-CRM-051) : recherche ou bien confié, chiffre
 * clé et prochaine échéance. Critère CA-CRM-17.
 *
 * <p>Route de lecture : ni abonnement en lecture seule (402), ni module à activer, ni rejeu.
 */
@BackendE2ETest
class DossierSummariesBackendE2ETest extends BaseBackendE2ETest {

    /**
     * Agence propre au test : le réglage « mes dossiers » ne déborde pas sur les autres classes.
     */
    private static final String ORG = "ORG-SUMMARIES";

    private static final String OTHER = "ORG-SUMMARIES-2";
    private static final String URL = "/api/v1/dossiers/summaries";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossierRepository;
    @Autowired private AnnonceRepository annonceRepository;
    @Autowired private TaskRepository taskRepository;
    @Autowired private PropertyRepository propertyRepository;
    @Autowired private MandateRepository mandateRepository;
    @PersistenceContext private EntityManager entityManager;

    private RequestPostProcessor amine;
    private RequestPostProcessor salma;
    private RequestPostProcessor manager;
    private RequestPostProcessor admin;

    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private MockHttpServletRequestBuilder org(MockHttpServletRequestBuilder b) {
        return b.header(TENANT_HEADER, ORG);
    }

    /** Dossier à la première étape du workflow de son type. */
    private Dossier dossier(String org, String name, String caseType, String agent) {
        DossierWorkflow workflow =
                DossierWorkflowCatalog.systemWorkflow(
                                DossierStatusCodes.effectiveCaseType(caseType))
                        .orElseThrow();
        String code = workflow.initialState();
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withLeadName(name)
                        .withCaseType(caseType)
                        .withStatus(
                                DossierStatusCodes.project(code, workflow.state(code).orElse(null)))
                        .persist();
        d.setStatusCode(code);
        d.setAssignedTo(agent);
        return dossierRepository.save(d);
    }

    private Dossier seeker(String name, String caseType, String agent, Map<String, Object> wish) {
        Dossier d = dossier(ORG, name, caseType, agent);
        d.setSearchCriteria(wish);
        return dossierRepository.save(d);
    }

    private Annonce annonce(String title, AnnonceType type, String price) {
        Annonce a =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle(title)
                        .withCategory("APARTMENT")
                        .withType(type)
                        .withSurface(92.0)
                        .withCity("Tanger")
                        .withPrice(new BigDecimal(price))
                        .withCurrency("MAD")
                        .persist();
        a.setRooms(4);
        a.setBedrooms(3);
        a.setDistrict("Malabata");
        return annonceRepository.save(a);
    }

    private TaskEntity task(Dossier d, String title, LocalDateTime due, TaskStatus status) {
        TaskEntity t = new TaskEntity();
        t.setOrgId(d.getOrgId());
        t.setDossierId(d.getId());
        t.setTitle(title);
        t.setPriority(TaskPriority.MEDIUM);
        t.setStatus(status);
        t.setDueDate(due);
        return taskRepository.save(t);
    }

    private long appointment(Dossier d, LocalDateTime start, AppointmentStatus status) {
        return testDataBuilder
                .appointmentBuilder()
                .withDossier(d)
                .withStatus(status)
                .withTimeRange(start, start.plusHours(1))
                .withLocation("Agence Malabata")
                .persist()
                .getId();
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

    private static String ids(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /** Résumés indexés par dossier. */
    private Map<Long, JsonNode> summaries(RequestPostProcessor user, Long... ids) throws Exception {
        fresh();
        JsonNode list =
                objectMapper.readTree(
                        mockMvc.perform(org(get(URL)).param("ids", ids(List.of(ids))).with(user))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        Map<Long, JsonNode> byId = new HashMap<>();
        list.forEach(n -> byId.put(n.get("id").asLong(), n));
        return byId;
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(n -> values.add(n.asText()));
        return values;
    }

    @BeforeEach
    void setUp() throws Exception {
        amine = asUser(ORG, "agent-amine", "AGENT");
        salma = asUser(ORG, "agent-salma", "AGENT");
        manager = asUser(ORG, "manager-1", "MANAGER");
        admin = asUser(ORG, "admin-1", "ADMIN");
        restrict(false);
    }

    @Test
    void un_acquereur_montre_sa_recherche_et_son_budget_maximum() throws Exception {
        Dossier buyer =
                seeker(
                        "Acquéreur",
                        "CRM_LEAD_BUY",
                        "agent-amine",
                        Map.of(
                                "categories",
                                List.of("APARTMENT"),
                                "cities",
                                List.of("Tanger"),
                                "districts",
                                List.of("Malabata", "Iberia"),
                                "budgetMax",
                                2400000,
                                "surfaceMin",
                                90.0,
                                "roomsMin",
                                3));

        JsonNode s = summaries(amine, buyer.getId()).get(buyer.getId());

        assertThat(s.get("caseType").asText()).isEqualTo("CRM_LEAD_BUY");
        assertThat(s.get("subject").get("kind").asText()).isEqualTo("SEARCH");
        assertThat(texts(s.get("subject").get("categories"))).containsExactly("APARTMENT");
        assertThat(texts(s.get("subject").get("cities"))).containsExactly("Tanger");
        assertThat(texts(s.get("subject").get("districts"))).containsExactly("Malabata", "Iberia");
        assertThat(s.get("subject").get("surface").asDouble()).isEqualTo(90.0);
        assertThat(s.get("subject").get("rooms").asInt()).isEqualTo(3);
        assertThat(s.get("subject").get("title").isNull()).isTrue();
        assertThat(s.get("amount").get("kind").asText()).isEqualTo("BUDGET_MAX");
        assertThat(s.get("amount").get("value").decimalValue()).isEqualByComparingTo("2400000");
        assertThat(s.get("next").isNull()).isTrue();
    }

    @Test
    void un_locataire_montre_son_loyer_maximum_et_un_prospect_n_a_pas_de_chiffre_cle()
            throws Exception {
        Map<String, Object> wish = Map.of("cities", List.of("Tanger"), "budgetMax", 9000);
        Dossier tenant = seeker("Locataire", "CRM_LEAD_RENT", "agent-amine", wish);
        Dossier prospect = seeker("Prospect", "CRM_LEAD", "agent-amine", wish);
        // Type non renseigné : un prospect, comme partout ailleurs.
        Dossier untyped = seeker("Sans type", null, "agent-amine", wish);
        // Un budget seul est un chiffre clé, pas une recherche à décrire.
        Dossier budgetOnly =
                seeker("Budget seul", "CRM_LEAD_RENT", "agent-amine", Map.of("budgetMax", 7000));
        Dossier nothing = dossier(ORG, "Rien de connu", "CRM_LEAD_BUY", "agent-amine");

        Map<Long, JsonNode> s =
                summaries(
                        amine,
                        tenant.getId(),
                        prospect.getId(),
                        untyped.getId(),
                        budgetOnly.getId(),
                        nothing.getId());

        assertThat(s.get(tenant.getId()).get("amount").get("kind").asText()).isEqualTo("RENT_MAX");
        assertThat(s.get(tenant.getId()).get("amount").get("value").decimalValue())
                .isEqualByComparingTo("9000");
        assertThat(s.get(prospect.getId()).get("subject").get("kind").asText()).isEqualTo("SEARCH");
        assertThat(s.get(prospect.getId()).get("amount").isNull()).isTrue();
        assertThat(s.get(untyped.getId()).get("caseType").asText()).isEqualTo("CRM_LEAD");
        assertThat(s.get(untyped.getId()).get("amount").isNull()).isTrue();
        assertThat(s.get(budgetOnly.getId()).get("subject").isNull()).isTrue();
        assertThat(s.get(budgetOnly.getId()).get("amount").get("kind").asText())
                .isEqualTo("RENT_MAX");
        assertThat(s.get(nothing.getId()).get("subject").isNull()).isTrue();
        assertThat(s.get(nothing.getId()).get("amount").isNull()).isTrue();
    }

    @Test
    void un_mandat_montre_le_bien_confie_et_son_prix_affiche_ou_son_loyer_demande()
            throws Exception {
        Annonce flat = annonce("Appartement vue mer", AnnonceType.SALE, "2350000");
        Dossier seller = dossier(ORG, "Vendeur", "CRM_MANDATE_SALE", "agent-amine");
        seller.setAnnonceId(flat.getId());
        // Les critères d'un mandat ne décrivent pas le bien : ils sont ignorés.
        seller.setSearchCriteria(Map.of("budgetMax", 1));
        dossierRepository.save(seller);

        Annonce rental = annonce("Studio meublé", AnnonceType.RENT, "6500");
        Dossier landlord = dossier(ORG, "Bailleur", "CRM_MANDATE_RENT", "agent-amine");
        landlord.setAnnonceId(rental.getId());
        dossierRepository.save(landlord);

        Dossier empty = dossier(ORG, "Vendeur sans bien", "CRM_MANDATE_SALE", "agent-amine");

        Map<Long, JsonNode> s = summaries(amine, seller.getId(), landlord.getId(), empty.getId());

        JsonNode sale = s.get(seller.getId());
        assertThat(sale.get("subject").get("kind").asText()).isEqualTo("PROPERTY");
        assertThat(sale.get("subject").get("title").asText()).isEqualTo("Appartement vue mer");
        assertThat(texts(sale.get("subject").get("categories"))).containsExactly("APARTMENT");
        assertThat(sale.get("subject").get("surface").asDouble()).isEqualTo(92.0);
        assertThat(sale.get("subject").get("rooms").asInt()).isEqualTo(4);
        assertThat(sale.get("subject").get("bedrooms").asInt()).isEqualTo(3);
        assertThat(texts(sale.get("subject").get("cities"))).containsExactly("Tanger");
        assertThat(texts(sale.get("subject").get("districts"))).containsExactly("Malabata");
        assertThat(sale.get("amount").get("kind").asText()).isEqualTo("LISTED_PRICE");
        assertThat(sale.get("amount").get("value").decimalValue()).isEqualByComparingTo("2350000");
        assertThat(sale.get("amount").get("currency").asText()).isEqualTo("MAD");

        JsonNode rent = s.get(landlord.getId());
        assertThat(rent.get("amount").get("kind").asText()).isEqualTo("ASKED_RENT");
        assertThat(rent.get("amount").get("value").decimalValue()).isEqualByComparingTo("6500");

        assertThat(s.get(empty.getId()).get("subject").isNull()).isTrue();
        assertThat(s.get(empty.getId()).get("amount").isNull()).isTrue();
    }

    @Test
    void sans_annonce_un_mandat_signe_sur_atlas_montre_le_bien_du_proprietaire() throws Exception {
        PropertyEntity villa = new PropertyEntity();
        villa.setOrgId("ORG-OWNER-SUMMARIES");
        villa.setTitle("Villa Cap Spartel");
        villa.setPropertyType("HOUSE");
        villa.setTransactionType("SALE");
        villa.setCity("Tanger");
        villa.setDistrict("Cap Spartel");
        villa.setSurface(310.0);
        villa.setRooms(7);
        villa.setExpectedPrice(new BigDecimal("8900000"));
        villa.setCurrency("MAD");
        villa = propertyRepository.saveAndFlush(villa);

        Dossier seller = dossier(ORG, "Vendeur Atlas", "CRM_MANDATE_SALE", "agent-amine");
        mandate(ORG, villa.getId(), seller.getId(), 9001L);
        // Le bien appartient à son propriétaire, pas à l'agence : il se lit par le mandat.

        Map<Long, JsonNode> s = summaries(amine, seller.getId());

        JsonNode sale = s.get(seller.getId());
        assertThat(sale.get("subject").get("kind").asText()).isEqualTo("PROPERTY");
        assertThat(sale.get("subject").get("title").asText()).isEqualTo("Villa Cap Spartel");
        assertThat(texts(sale.get("subject").get("categories"))).containsExactly("HOUSE");
        assertThat(texts(sale.get("subject").get("districts"))).containsExactly("Cap Spartel");
        assertThat(sale.get("subject").get("rooms").asInt()).isEqualTo(7);
        assertThat(sale.get("amount").get("kind").asText()).isEqualTo("LISTED_PRICE");
        assertThat(sale.get("amount").get("value").decimalValue()).isEqualByComparingTo("8900000");
        // L'adresse et le titre foncier du bien ne sortent jamais.
        assertThat(sale.get("subject").has("address")).isFalse();
    }

    @Test
    void un_bien_confie_hors_atlas_montre_le_bien_saisi_par_l_agence() throws Exception {
        Annonce flat = annonce("Appartement Iberia", AnnonceType.SALE, "1150000");
        String url = "/api/v1/annonces/" + flat.getId() + "/entrustment";
        mockMvc.perform(
                        org(put(url))
                                .with(amine)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"origin\":\"PAPER\"}"))
                .andExpect(status().isOk());
        long id =
                objectMapper
                        .readTree(
                                mockMvc.perform(org(get(url)).with(amine))
                                        .andExpect(status().isOk())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("dossierId")
                        .asLong();
        // Ni annonce sur le dossier, ni mandat signé : le bien est celui de l'affaire.
        assertThat(dossierRepository.findById(id).orElseThrow().getAnnonceId()).isNull();

        JsonNode paper = summaries(amine, id).get(id);

        assertThat(paper.get("caseType").asText()).isEqualTo("CRM_MANDATE_SALE");
        assertThat(paper.get("subject").get("kind").asText()).isEqualTo("PROPERTY");
        assertThat(paper.get("subject").get("title").asText()).isEqualTo("Appartement Iberia");
        assertThat(paper.get("amount").get("kind").asText()).isEqualTo("LISTED_PRICE");
        assertThat(paper.get("amount").get("value").decimalValue()).isEqualByComparingTo("1150000");
        assertThat(paper.get("subject").has("address")).isFalse();

        // Le prix de l'annonce baisse : la liste montre le prix affiché, pas celui du premier jour.
        Annonce lowered = annonceRepository.findById(flat.getId()).orElseThrow();
        lowered.setPrice(new BigDecimal("1050000"));
        lowered.setTitle("Appartement Iberia rénové");
        annonceRepository.saveAndFlush(lowered);
        paper = summaries(amine, id).get(id);
        assertThat(paper.get("amount").get("value").decimalValue()).isEqualByComparingTo("1050000");
        assertThat(paper.get("subject").get("title").asText())
                .isEqualTo("Appartement Iberia rénové");

        // Sans mandat signé, seul un bien saisi par cette agence se lit (R-CRM-08).
        Long propertyId = annonceRepository.findById(flat.getId()).orElseThrow().getPropertyId();
        // La colonne ne se modifie pas par l'entité : écriture directe.
        entityManager
                .createNativeQuery("UPDATE property SET entered_by_org_id = :org WHERE id = :id")
                .setParameter("org", OTHER)
                .setParameter("id", propertyId)
                .executeUpdate();

        JsonNode hidden = summaries(amine, id).get(id);

        assertThat(hidden.get("subject").isNull()).isTrue();
        assertThat(hidden.get("amount").isNull()).isTrue();
    }

    private void mandate(String agency, Long propertyId, Long dossierId, long proposal) {
        LocalDateTime now = LocalDateTime.now();
        MandateEntity m = new MandateEntity();
        m.setOwnerOrgId("ORG-OWNER-SUMMARIES");
        m.setAgencyOrgId(agency);
        m.setPropertyId(propertyId);
        m.setRequestId(proposal);
        m.setProposalId(proposal);
        m.setMandateType("SIMPLE");
        m.setDurationMonths(3);
        m.setCommissionKind("PERCENT");
        m.setCommissionValue(new BigDecimal("2.5"));
        m.setCommissionPayer("SELLER");
        m.setStatus("MANDATE_ACTIVE");
        m.setStartsAt(now);
        m.setEndsAt(now.plusMonths(3));
        m.setDossierId(dossierId);
        m.setCreatedAt(now);
        m.setUpdatedAt(now);
        mandateRepository.saveAndFlush(m);
    }

    @Test
    void la_prochaine_action_est_la_plus_proche_entre_rendez_vous_et_taches() throws Exception {
        LocalDateTime now = LocalDateTime.now();

        Dossier visit = dossier(ORG, "Visite d'abord", "CRM_LEAD_BUY", "agent-amine");
        long soon = appointment(visit, now.plusDays(1), AppointmentStatus.CONFIRMED);
        appointment(visit, now.plusDays(4), AppointmentStatus.SCHEDULED);
        task(visit, "Envoyer le compromis", now.plusDays(2), TaskStatus.TODO);

        Dossier call = dossier(ORG, "Tâche d'abord", "CRM_LEAD_BUY", "agent-amine");
        appointment(call, now.plusDays(3), AppointmentStatus.SCHEDULED);
        TaskEntity first = task(call, "Rappeler le client", now.plusDays(1), TaskStatus.TODO);

        Dossier late = dossier(ORG, "En retard", "CRM_LEAD_RENT", "agent-amine");
        appointment(late, now.plusHours(2), AppointmentStatus.SCHEDULED);
        TaskEntity overdue = task(late, "Relancer", now.minusDays(2), TaskStatus.IN_PROGRESS);

        // Ne comptent pas : rendez-vous passé, annulé ou non honoré, tâche terminée ou annulée.
        Dossier quiet = dossier(ORG, "Rien à venir", "CRM_LEAD", "agent-amine");
        appointment(quiet, now.minusDays(1), AppointmentStatus.SCHEDULED);
        appointment(quiet, now.plusDays(1), AppointmentStatus.CANCELLED);
        appointment(quiet, now.plusDays(2), AppointmentStatus.NO_SHOW);
        task(quiet, "Faite", now.plusDays(1), TaskStatus.COMPLETED);
        task(quiet, "Abandonnée", now.minusDays(1), TaskStatus.CANCELLED);

        Dossier undated = dossier(ORG, "Sans échéance", "CRM_LEAD", "agent-amine");
        TaskEntity open = task(undated, "Compléter la fiche", null, TaskStatus.TODO);
        task(undated, "Autre tâche sans date", null, TaskStatus.TODO);

        Dossier mixed = dossier(ORG, "Datée avant non datée", "CRM_LEAD", "agent-amine");
        task(mixed, "Sans date", null, TaskStatus.TODO);
        TaskEntity dated = task(mixed, "Avec date", now.plusDays(9), TaskStatus.TODO);

        Map<Long, JsonNode> s =
                summaries(
                        amine,
                        visit.getId(),
                        call.getId(),
                        late.getId(),
                        quiet.getId(),
                        undated.getId(),
                        mixed.getId());

        JsonNode v = s.get(visit.getId()).get("next");
        assertThat(v.get("kind").asText()).isEqualTo("APPOINTMENT");
        assertThat(v.get("id").asLong()).isEqualTo(soon);
        assertThat(v.get("place").asText()).isEqualTo("Agence Malabata");
        assertThat(v.get("title").isNull()).isTrue();
        assertThat(v.get("late").asBoolean()).isFalse();
        assertThat(v.get("at").asText()).isNotBlank();

        JsonNode c = s.get(call.getId()).get("next");
        assertThat(c.get("kind").asText()).isEqualTo("TASK");
        assertThat(c.get("id").asLong()).isEqualTo(first.getId());
        assertThat(c.get("title").asText()).isEqualTo("Rappeler le client");
        assertThat(c.get("late").asBoolean()).isFalse();

        JsonNode l = s.get(late.getId()).get("next");
        assertThat(l.get("kind").asText()).isEqualTo("TASK");
        assertThat(l.get("id").asLong()).isEqualTo(overdue.getId());
        assertThat(l.get("late").asBoolean()).isTrue();

        assertThat(s.get(quiet.getId()).get("next").isNull()).isTrue();

        JsonNode u = s.get(undated.getId()).get("next");
        assertThat(u.get("id").asLong()).isEqualTo(open.getId());
        assertThat(u.get("at").isNull()).isTrue();
        assertThat(u.get("late").asBoolean()).isFalse();

        assertThat(s.get(mixed.getId()).get("next").get("id").asLong()).isEqualTo(dated.getId());
    }

    @Test
    void une_autre_agence_n_obtient_aucun_resume() throws Exception {
        Dossier mine = seeker("Chez nous", "CRM_LEAD_BUY", "agent-amine", Map.of("budgetMax", 1));
        Dossier theirs = dossier(OTHER, "Chez eux", "CRM_LEAD_BUY", null);
        task(theirs, "Tâche de l'autre agence", LocalDateTime.now().plusDays(1), TaskStatus.TODO);
        fresh();

        mockMvc.perform(
                        get(URL).header(TENANT_HEADER, OTHER)
                                .param("ids", mine.getId() + "," + theirs.getId())
                                .with(asUser(OTHER, "manager-2", "MANAGER")))
                .andExpect(status().isOk())
                .andExpect(
                        r -> {
                            JsonNode list =
                                    objectMapper.readTree(r.getResponse().getContentAsString());
                            assertThat(list).hasSize(1);
                            assertThat(list.get(0).get("id").asLong()).isEqualTo(theirs.getId());
                        });

        // Et l'inverse : l'agence ne lit rien du dossier de l'autre, ni sa tâche.
        assertThat(summaries(manager, mine.getId(), theirs.getId())).containsOnlyKeys(mine.getId());
    }

    @Test
    void CA_CRM_17_avec_mes_dossiers_un_agent_n_a_pas_le_resume_du_dossier_d_une_collegue()
            throws Exception {
        Dossier own = seeker("À Amine", "CRM_LEAD_BUY", "agent-amine", Map.of("budgetMax", 1));
        Dossier hers = seeker("À Salma", "CRM_LEAD_BUY", "agent-salma", Map.of("budgetMax", 2));
        task(hers, "Tâche de Salma", LocalDateTime.now().plusDays(1), TaskStatus.TODO);
        Dossier free = dossier(ORG, "À attribuer", "CRM_LEAD", null);
        Long[] all = {own.getId(), hers.getId(), free.getId()};

        // Sans le réglage, toute l'agence se lit.
        assertThat(summaries(amine, all)).containsOnlyKeys(all);

        restrict(true);

        assertThat(summaries(amine, all)).containsOnlyKeys(own.getId(), free.getId());
        assertThat(summaries(salma, all)).containsOnlyKeys(hers.getId(), free.getId());
        // Le manager et l'administrateur lisent toujours toute l'agence.
        assertThat(summaries(manager, all)).containsOnlyKeys(all);
        assertThat(summaries(admin, all)).containsOnlyKeys(all);
    }

    @Test
    void un_dossier_archive_ou_inconnu_n_a_pas_de_resume_et_l_ordre_demande_est_garde()
            throws Exception {
        Dossier a = dossier(ORG, "A", "CRM_LEAD", "agent-amine");
        Dossier b = dossier(ORG, "B", "CRM_LEAD", "agent-amine");
        fresh();

        JsonNode list =
                objectMapper.readTree(
                        mockMvc.perform(
                                        org(get(URL))
                                                .param(
                                                        "ids",
                                                        b.getId()
                                                                + ",999999999,"
                                                                + a.getId()
                                                                + ","
                                                                + b.getId())
                                                .with(amine))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());

        List<Long> order = new ArrayList<>();
        list.forEach(n -> order.add(n.get("id").asLong()));
        assertThat(order).containsExactly(b.getId(), a.getId());
    }

    @Test
    void sans_identifiant_ou_au_dela_de_la_limite_la_demande_est_refusee() throws Exception {
        mockMvc.perform(org(get(URL)).with(amine)).andExpect(status().isBadRequest());
        mockMvc.perform(org(get(URL)).param("ids", "").with(amine))
                .andExpect(status().isBadRequest());
        mockMvc.perform(org(get(URL)).param("ids", "abc").with(amine))
                .andExpect(status().isBadRequest());

        List<Long> many = new ArrayList<>();
        for (long i = 1; i <= DossierSummaryService.MAX_IDS + 1; i++) {
            many.add(i);
        }
        mockMvc.perform(org(get(URL)).param("ids", ids(many)).with(amine))
                .andExpect(status().isBadRequest());
        // La limite elle-même passe.
        mockMvc.perform(
                        org(get(URL))
                                .param("ids", ids(many.subList(0, DossierSummaryService.MAX_IDS)))
                                .with(amine))
                .andExpect(status().isOk());
    }

    @Test
    void sans_role_d_agence_la_route_est_refusee() throws Exception {
        mockMvc.perform(org(get(URL)).param("ids", "1")).andExpect(status().isUnauthorized());
        mockMvc.perform(org(get(URL)).param("ids", "1").with(asUser(ORG, "owner-1", "OWNER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void le_nombre_de_requetes_ne_depend_pas_du_nombre_de_dossiers() throws Exception {
        List<Long> ids = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < 5; i++) {
            Dossier buyer =
                    seeker(
                            "Acquéreur " + i,
                            "CRM_LEAD_BUY",
                            "agent-amine",
                            Map.of("cities", List.of("Tanger"), "budgetMax", 1000000 + i));
            task(buyer, "Rappeler " + i, now.plusDays(i + 1), TaskStatus.TODO);
            appointment(buyer, now.plusDays(i + 2), AppointmentStatus.SCHEDULED);
            ids.add(buyer.getId());

            Annonce flat = annonce("Bien " + i, AnnonceType.SALE, "1500000");
            Dossier seller = dossier(ORG, "Vendeur " + i, "CRM_MANDATE_SALE", "agent-amine");
            seller.setAnnonceId(flat.getId());
            dossierRepository.save(seller);
            task(seller, "Estimer " + i, now.plusDays(i + 1), TaskStatus.TODO);
            ids.add(seller.getId());
        }

        // Un premier appel met en cache ce qui se lit une fois par agence (réglages, droits).
        summaries(amine, ids.get(0), ids.get(1));
        long two = statements(ids.subList(0, 2));
        long ten = statements(ids);

        assertThat(ten).isEqualTo(two);
    }

    /**
     * Requêtes de l'appel. Le compteur est celui de tout le serveur : une tâche de fond (relance
     * des webhooks, notifications) qui passe pendant la mesure s'y ajoute. Elle ne peut qu'ajouter,
     * jamais retrancher : la plus petite de trois mesures est celle de l'appel seul.
     */
    private long statements(List<Long> ids) throws Exception {
        long least = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            least = Math.min(least, statementsOnce(ids));
        }
        return least;
    }

    private long statementsOnce(List<Long> ids) throws Exception {
        fresh();
        Statistics stats = entityManager.unwrap(Session.class).getSessionFactory().getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();
        JsonNode list =
                objectMapper.readTree(
                        mockMvc.perform(org(get(URL)).param("ids", ids(ids)).with(amine))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString());
        assertThat(list).hasSize(ids.size());
        return stats.getPrepareStatementCount();
    }
}
