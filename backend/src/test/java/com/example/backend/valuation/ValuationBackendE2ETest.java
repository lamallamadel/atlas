package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 4 : estimation d'un bien à partir des prix affichés. Le calcul est fait de règles ;
 * sous trois annonces comparables il n'y a aucun chiffre ; rien ne désigne l'annonce d'une autre
 * agence.
 *
 * <p>Rejeu : sans objet. Chaque demande est un calcul de plus, gardé tel quel ; deux demandes
 * donnent deux estimations aux mêmes chiffres ({@link #theSameRequestGivesTheSameFiguresTwice}).
 */
@BackendE2ETest
class ValuationBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-VAL-A";
    private static final String B = "ORG-VAL-B";
    private static final String AGENT_1 = "u-agent-1";
    private static final String AGENT_2 = "u-agent-2";
    private static final String B_TITLE = "Appartement de Rivale Immo";

    @Autowired private AgencyStates agencies;
    @Autowired private ValuationRepository valuations;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @BeforeEach
    void agenciesWithTheAgentOn() throws Exception {
        agencies.active(A);
        agencies.active(B);
        agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        agent(true);
    }

    // ── Gestes ────────────────────────────────────────────────────────────────

    private void agent(boolean on) throws Exception {
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private static AnnonceCreateRequest flat(String district, double surface, long price) {
        AnnonceCreateRequest r = new AnnonceCreateRequest();
        r.setTitle("Appartement à estimer");
        r.setDescription(
                "Bel appartement de 3 pièces, cuisine équipée, deux chambres, parking en sous-sol,"
                        + " ascenseur et gardien, à deux pas du tramway.");
        r.setType(AnnonceType.SALE);
        r.setCategory("Appartement");
        r.setAddress("12 rue des Oliviers");
        r.setCity("Casablanca");
        r.setDistrict(district);
        r.setSurface(surface);
        r.setPrice(BigDecimal.valueOf(price));
        r.setCurrency("MAD");
        r.setFloor(2);
        r.setPropertyCondition("bon_etat");
        r.setPhotos(
                List.of(
                        "https://cdn.example.ma/1.jpg",
                        "https://cdn.example.ma/2.jpg",
                        "https://cdn.example.ma/3.jpg"));
        return r;
    }

    private long created(String orgId, String agent, AnnonceCreateRequest r) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/annonces")
                                        .header(TENANT_HEADER, orgId)
                                        .with(asUser(orgId, agent, "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(r)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    /** Annonce créée puis publiée par {@code agent}, par l'API. */
    private long published(String orgId, String agent, AnnonceCreateRequest r) throws Exception {
        long id = created(orgId, agent, r);
        mockMvc.perform(
                        post("/api/v1/annonces/{id}/transitions", id)
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"transitionCode\":\"ANN_T_PUBLISH\"}"))
                .andExpect(status().isOk());
        return id;
    }

    /** Annonce de l'agence B, publiée : elle sert de comparable à l'agence A. */
    private long rival(String district, double surface, long price) throws Exception {
        AnnonceCreateRequest r = flat(district, surface, price);
        r.setTitle(B_TITLE);
        return published(B, "u-b-agent", r);
    }

    /** {@code count} annonces de B de 100 m² dans le quartier, de 10 000 DH le m² en montant. */
    private List<Long> rivals(String district, int count) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(rival(district, 100, 1_000_000L + i * 100_000L));
        }
        return ids;
    }

    private long subject(String agent) throws Exception {
        return published(A, agent, flat("Maârif", 100, 1_500_000));
    }

    private ResultActions estimate(String orgId, String user, String role, long id, String body)
            throws Exception {
        return mockMvc.perform(
                post("/api/v1/annonces/{id}/valuations", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions estimate(long id, String body) throws Exception {
        return estimate(A, "u-admin", "ADMIN", id, body);
    }

    private ResultActions page(String orgId, String user, String role, long id) throws Exception {
        return mockMvc.perform(
                get("/api/v1/annonces/{id}/valuations", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role)));
    }

    private ResultActions read(String orgId, String user, String role, long id) throws Exception {
        return mockMvc.perform(
                get("/api/v1/valuations/{id}", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role)));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    /** Relit depuis la base, pas depuis la session du test. */
    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    private long count(long annonceId) {
        fresh();
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM valuation WHERE annonce_id = ?", Long.class, annonceId);
    }

    private void restrict(boolean on) throws Exception {
        fresh();
        mockMvc.perform(
                        put("/api/v1/team/settings")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":" + on + "}"))
                .andExpect(status().isOk());
        fresh();
    }

    // ── Calcul ────────────────────────────────────────────────────────────────

    /**
     * CA-AGT-041 : huit annonces comparables dans le quartier donnent une fourchette, une médiane
     * et la fiabilité Bonne, avec la version des règles. Relue, l'estimation est identique, même
     * après la publication d'une annonce de plus ou le retrait d'une annonce comparable
     * (EX-AGT-089, CA-AGT-046).
     */
    @Test
    void eightComparablesInTheDistrictGiveARangeAndAGoodReliability() throws Exception {
        long id = subject(AGENT_1);
        List<Long> rivalIds = rivals("Maârif", 8);

        ResultActions done = estimate(id, "{}");

        done.andExpect(status().isCreated())
                .andExpect(jsonPath("$.annonceId").value((int) id))
                .andExpect(jsonPath("$.rulesVersion").value(ValuationRules.VERSION))
                .andExpect(jsonPath("$.scope").value("DISTRICT"))
                .andExpect(jsonPath("$.comparablesCount").value(8))
                .andExpect(jsonPath("$.low").value(1_180_000))
                .andExpect(jsonPath("$.median").value(1_350_000))
                .andExpect(jsonPath("$.high").value(1_530_000))
                .andExpect(jsonPath("$.pricePerM2").value(13_500))
                .andExpect(jsonPath("$.currency").value("MAD"))
                .andExpect(jsonPath("$.reliability").value("GOOD"))
                .andExpect(jsonPath("$.basis").value("ASKING_PRICES"))
                .andExpect(jsonPath("$.transaction").value("SALE"))
                .andExpect(jsonPath("$.district").value("Maârif"))
                .andExpect(jsonPath("$.surface").value(100.0))
                .andExpect(jsonPath("$.floorBand").value("LOW"))
                .andExpect(jsonPath("$.condition").value("bon_etat"))
                .andExpect(jsonPath("$.corrections", hasSize(3)))
                .andExpect(jsonPath("$.corrections[0].code").value("SURFACE"))
                .andExpect(jsonPath("$.corrections[0].reference").value(100.0))
                .andExpect(jsonPath("$.corrections[1].value").value("LOW"))
                .andExpect(jsonPath("$.comparables", hasSize(8)))
                .andExpect(jsonPath("$.comparables[0].pricePerM2").value(10_000))
                .andExpect(jsonPath("$.comparables[7].pricePerM2").value(17_000));
        JsonNode first = json(done);
        long valuationId = first.get("id").asLong();

        fresh();
        assertThat(json(read(A, "u-admin", "ADMIN", valuationId).andExpect(status().isOk())))
                .isEqualTo(first);

        rival("Maârif", 100, 3_000_000);
        fresh();
        assertThat(json(read(A, AGENT_1, "AGENT", valuationId).andExpect(status().isOk())))
                .isEqualTo(first);

        // CA-AGT-046 : l'autre agence retire deux annonces comparables. L'estimation gardée ne
        // change pas ; une estimation refaite ne compte plus que les annonces encore publiées.
        for (long retired : rivalIds.subList(0, 2)) {
            mockMvc.perform(
                            post("/api/v1/annonces/{id}/transitions", retired)
                                    .header(TENANT_HEADER, B)
                                    .with(asUser(B, "u-admin", "ADMIN"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            "{\"transitionCode\":\"ANN_T_SUSPEND\","
                                                    + "\"reasonCode\":\"OWNER_PAUSE\"}"))
                    .andExpect(status().isOk());
        }
        fresh();
        assertThat(json(read(A, AGENT_1, "AGENT", valuationId).andExpect(status().isOk())))
                .isEqualTo(first);
        ResultActions again = estimate(id, "{}");
        again.andExpect(status().isCreated())
                .andExpect(jsonPath("$.comparablesCount").value(7))
                .andExpect(jsonPath("$.reliability").value("MEDIUM"));
        long secondId = json(again).get("id").asLong();
        fresh();
        assertThat(json(read(A, "u-admin", "ADMIN", valuationId).andExpect(status().isOk())))
                .isEqualTo(first);

        page(A, "u-manager", "MANAGER", id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.readable").value(true))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.latest.id").value((int) secondId))
                .andExpect(jsonPath("$.defaults.district").value("Maârif"))
                .andExpect(jsonPath("$.defaults.floorBand").value("LOW"));
    }

    /** Ce que l'agent confirme l'emporte sur l'annonce, et les corrections s'additionnent. */
    @Test
    void whatTheAgentConfirmsReplacesTheAnnonceAndIsCorrected() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 5);

        estimate(id, "{\"surface\":120,\"floorBand\":\"GROUND\",\"condition\":\"a_renover\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.surface").value(120.0))
                .andExpect(jsonPath("$.reliability").value("MEDIUM"))
                .andExpect(jsonPath("$.corrections[0].percent").value(-5.0))
                .andExpect(jsonPath("$.corrections[1].percent").value(-3.0))
                .andExpect(jsonPath("$.corrections[2].percent").value(-10.0))
                // Quartiles 11 000, 12 000, 13 000 DH le m², × 0,82, × 120 m².
                .andExpect(jsonPath("$.low").value(1_080_000))
                .andExpect(jsonPath("$.median").value(1_180_000))
                .andExpect(jsonPath("$.high").value(1_280_000))
                .andExpect(jsonPath("$.pricePerM2").value(9_800));
    }

    /**
     * CA-AGT-042 : deux annonces comparables dans le quartier, aucun chiffre ; élargie à la ville,
     * l'estimation a ses chiffres et la fiabilité Faible.
     */
    @Test
    void twoComparablesGiveNoFigureUntilTheScopeIsWidenedToTheCity() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 2);
        rivals("Gauthier", 3);

        estimate(id, "{}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("DISTRICT"))
                .andExpect(jsonPath("$.comparablesCount").value(2))
                .andExpect(jsonPath("$.low").value(nullValue()))
                .andExpect(jsonPath("$.median").value(nullValue()))
                .andExpect(jsonPath("$.high").value(nullValue()))
                .andExpect(jsonPath("$.pricePerM2").value(nullValue()))
                .andExpect(jsonPath("$.reliability").value(nullValue()))
                .andExpect(jsonPath("$.corrections", hasSize(0)))
                .andExpect(jsonPath("$.comparables", hasSize(2)));

        estimate(id, "{\"scope\":\"CITY\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("CITY"))
                .andExpect(jsonPath("$.comparablesCount").value(5))
                .andExpect(jsonPath("$.reliability").value("LOW"))
                .andExpect(jsonPath("$.median").value(1_100_000));
        assertThat(count(id)).isEqualTo(2);
    }

    /** La base refuse un chiffre sans les autres, et une fiabilité qui ne suit pas la zone. */
    @Test
    void theDatabaseRefusesAFigureAloneAndAReliabilityThatDoesNotFollowTheScope() throws Exception {
        long id = subject(AGENT_1);
        String insert =
                "INSERT INTO valuation (org_id, annonce_id, transaction_kind, city, surface, scope,"
                        + " comparables_count, low, median, high, price_per_m2, reliability,"
                        + " rules_version, created_at) VALUES (?, ?, 'SALE', 'Casablanca', 100, ?,"
                        + " ?, ?, ?, ?, ?, ?, 1, ?)";
        LocalDateTime now = LocalDateTime.now();
        fresh();

        // Une médiane sans fourchette.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        A,
                                        id,
                                        "DISTRICT",
                                        2,
                                        null,
                                        1_000_000L,
                                        null,
                                        null,
                                        null,
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Des chiffres sans fiabilité.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        A,
                                        id,
                                        "DISTRICT",
                                        4,
                                        900_000L,
                                        1_000_000L,
                                        1_100_000L,
                                        10_000L,
                                        null,
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Des chiffres sous trois comparables.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        A,
                                        id,
                                        "DISTRICT",
                                        2,
                                        900_000L,
                                        1_000_000L,
                                        1_100_000L,
                                        10_000L,
                                        "MEDIUM",
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        // Une fourchette à l'envers.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        A,
                                        id,
                                        "DISTRICT",
                                        4,
                                        1_200_000L,
                                        1_000_000L,
                                        1_100_000L,
                                        10_000L,
                                        "MEDIUM",
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        // À l'échelle de la ville, la fiabilité est Faible.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        A,
                                        id,
                                        "CITY",
                                        9,
                                        900_000L,
                                        1_000_000L,
                                        1_100_000L,
                                        10_000L,
                                        "GOOD",
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        // L'annonce d'une autre agence.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        insert,
                                        B,
                                        id,
                                        "CITY",
                                        9,
                                        900_000L,
                                        1_000_000L,
                                        1_100_000L,
                                        10_000L,
                                        "LOW",
                                        now))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count(id)).isZero();
    }

    /**
     * EX-AGT-081 : ne comptent que les annonces publiées, de même type, de même transaction, de la
     * même ville, en dirhams, mises à jour depuis 12 mois au plus ; l'annonce estimée ne compte pas
     * et un bien publié par deux agences compte une fois.
     */
    @Test
    void onlyComparableAnnoncesAreKept() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 3);

        AnnonceCreateRequest villa = flat("Maârif", 100, 9_000_000);
        villa.setCategory("Villa");
        published(B, "u-b-agent", villa);
        AnnonceCreateRequest rent = flat("Maârif", 100, 9_000);
        rent.setType(AnnonceType.RENT);
        published(B, "u-b-agent", rent);
        AnnonceCreateRequest rabat = flat("Maârif", 100, 9_000_000);
        rabat.setCity("Rabat");
        published(B, "u-b-agent", rabat);
        AnnonceCreateRequest euros = flat("Maârif", 100, 9_000_000);
        euros.setCurrency("EUR");
        published(B, "u-b-agent", euros);
        created(B, "u-b-agent", flat("Maârif", 100, 9_000_000));
        long old = rival("Maârif", 100, 9_000_000);
        long twinA = published(A, AGENT_2, flat("Maârif", 100, 2_000_000));
        long twinB = rival("Maârif", 100, 9_000_000);
        fresh();
        jdbc.update(
                "UPDATE annonce SET updated_at = ? WHERE id = ?",
                LocalDateTime.now().minusMonths(13),
                old);
        jdbc.update(
                "INSERT INTO property (owner_org_id, title, transaction_type, city, district,"
                        + " verification_status, created_at, updated_at) VALUES (?, 'Bien partagé',"
                        + " 'SALE', 'Casablanca', 'Maârif', 'NONE', ?, ?)",
                A,
                LocalDateTime.now(),
                LocalDateTime.now());
        Long propertyId = jdbc.queryForObject("SELECT MAX(id) FROM property", Long.class);
        jdbc.update(
                "UPDATE annonce SET property_id = ? WHERE id IN (?, ?)", propertyId, twinA, twinB);
        entityManager.clear();

        // Les trois annonces de B, et celle de l'agence pour le bien publié deux fois.
        estimate(id, "{}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.comparablesCount").value(4))
                .andExpect(
                        jsonPath("$.comparables[*].pricePerM2")
                                .value(
                                        org.hamcrest.Matchers.contains(
                                                10_000, 11_000, 12_000, 20_000)))
                .andExpect(jsonPath("$.comparables[3].own").value(true))
                .andExpect(jsonPath("$.comparables[3].annonceId").value((int) twinA));
    }

    @Test
    void theSameRequestGivesTheSameFiguresTwice() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 4);

        JsonNode first = json(estimate(id, "{}").andExpect(status().isCreated()));
        JsonNode second = json(estimate(id, "{}").andExpect(status().isCreated()));

        assertThat(second.get("id").asLong()).isNotEqualTo(first.get("id").asLong());
        for (String field :
                List.of(
                        "low",
                        "median",
                        "high",
                        "pricePerM2",
                        "reliability",
                        "corrections",
                        "comparables")) {
            assertThat(second.get(field)).as(field).isEqualTo(first.get(field));
        }
        assertThat(count(id)).isEqualTo(2);
    }

    // ── Frontière entre agences ───────────────────────────────────────────────

    /**
     * CA-AGT-043, côté réponse : de l'annonce d'une autre agence, il ne sort que le quartier, la
     * surface et le prix au m². Ni son numéro, ni son titre, ni son agence ; la base ne garde rien
     * de plus.
     */
    @Test
    void nothingDesignatesTheAnnonceOfAnotherAgency() throws Exception {
        long id = subject(AGENT_1);
        List<Long> theirs = rivals("Maârif", 3);
        long ours = published(A, AGENT_2, flat("Maârif", 80, 1_000_000));

        ResultActions done = estimate(id, "{}").andExpect(status().isCreated());
        String body = done.andReturn().getResponse().getContentAsString();
        JsonNode comparables = objectMapper.readTree(body).get("comparables");

        assertThat(comparables).hasSize(4);
        int own = 0;
        for (JsonNode c : comparables) {
            List<String> fields = new ArrayList<>();
            c.fieldNames().forEachRemaining(fields::add);
            if (c.get("own").asBoolean()) {
                own++;
                assertThat(fields)
                        .containsExactlyInAnyOrder(
                                "district", "surface", "pricePerM2", "own", "annonceId", "title");
                assertThat(c.get("annonceId").asLong()).isEqualTo(ours);
            } else {
                assertThat(fields)
                        .containsExactlyInAnyOrder("district", "surface", "pricePerM2", "own");
            }
        }
        assertThat(own).isEqualTo(1);
        assertThat(body).doesNotContain(B).doesNotContain(B_TITLE).doesNotContain("u-b-agent");

        fresh();
        String stored =
                jdbc.queryForObject(
                        "SELECT CAST(comparables AS VARCHAR) FROM valuation WHERE annonce_id = ?",
                        String.class,
                        id);
        assertThat(stored).doesNotContain(B).doesNotContain(B_TITLE);
        for (Long theirId : theirs) {
            assertThat(stored).doesNotContain("\"annonceId\":" + theirId);
            assertThat(stored).doesNotContain("\"annonceId\": " + theirId);
        }
        String read = page(A, AGENT_1, "AGENT", id).andReturn().getResponse().getContentAsString();
        assertThat(read).doesNotContain(B).doesNotContain(B_TITLE);
    }

    /** Une autre agence n'estime pas ce bien et ne lit pas son estimation : 404. */
    @Test
    void anotherAgencyNeitherEstimatesNorReads() throws Exception {
        agencies.moduleOn(B, Feature.MODULE_AGENT_VALUATION);
        long id = subject(AGENT_1);
        rivals("Maârif", 3);
        long valuationId = json(estimate(id, "{}")).get("id").asLong();

        estimate(B, "u-b", "ADMIN", id, "{}").andExpect(status().isNotFound());
        page(B, "u-b", "ADMIN", id).andExpect(status().isNotFound());
        read(B, "u-b", "ADMIN", valuationId).andExpect(status().isNotFound());
        assertThat(count(id)).isEqualTo(1);
    }

    // ── Droits ────────────────────────────────────────────────────────────────

    /**
     * Un agent estime les biens de l'agence ; limité à ses dossiers, il n'a que les annonces qu'il
     * a créées (404 sur celle d'un collègue). Le manager et l'administrateur les ont toutes ; le
     * comptable et le particulier, aucune (EX-AGT-090).
     */
    @Test
    void anAgentLimitedToHisFilesOnlyEstimatesHisAnnonces() throws Exception {
        long other = subject(AGENT_2);
        rivals("Maârif", 3);

        long open =
                json(estimate(A, AGENT_1, "AGENT", other, "{}").andExpect(status().isCreated()))
                        .get("id")
                        .asLong();

        restrict(true);
        try {
            estimate(A, AGENT_1, "AGENT", other, "{}").andExpect(status().isNotFound());
            read(A, AGENT_1, "AGENT", open).andExpect(status().isNotFound());
            page(A, AGENT_1, "AGENT", other)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.readable").value(false))
                    .andExpect(jsonPath("$.latest").value(nullValue()))
                    .andExpect(jsonPath("$.defaults").value(nullValue()))
                    .andExpect(jsonPath("$.count").value(0));
            assertThat(count(other)).isEqualTo(1);

            estimate(A, AGENT_2, "AGENT", other, "{}").andExpect(status().isCreated());
            estimate(A, "u-manager", "MANAGER", other, "{}").andExpect(status().isCreated());
            estimate(A, "u-admin", "ADMIN", other, "{}").andExpect(status().isCreated());
            read(A, "u-manager", "MANAGER", open).andExpect(status().isOk());
        } finally {
            restrict(false);
        }

        estimate(A, "u-compta", "ACCOUNTANT", other, "{}").andExpect(status().isForbidden());
        page(A, "u-compta", "ACCOUNTANT", other).andExpect(status().isForbidden());
        read(A, "u-compta", "ACCOUNTANT", open).andExpect(status().isForbidden());
        estimate(A, "u-owner", "OWNER", other, "{}").andExpect(status().isForbidden());
        read(A, "u-owner", "OWNER", open).andExpect(status().isForbidden());
        assertThat(count(other)).isEqualTo(4);
    }

    // ── Refus ─────────────────────────────────────────────────────────────────

    @Test
    void anIncompleteOrUnknownInputIsRefusedAndNothingIsKept() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 3);

        refused(estimate(id, "{\"surface\":0}"), 400, "VALUATION_INPUT")
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        containsString(
                                                "Indiquez la surface pour estimer ce bien.")));
        refused(estimate(id, "{\"surface\":-12}"), 400, "VALUATION_INPUT");
        refused(estimate(id, "{\"floorBand\":\"PENTHOUSE\"}"), 400, "VALUATION_INPUT");
        refused(estimate(id, "{\"condition\":\"parfait\"}"), 400, "VALUATION_INPUT");
        refused(estimate(id, "{\"transaction\":\"EXCHANGE\"}"), 400, "VALUATION_INPUT");
        refused(estimate(id, "{\"scope\":\"COUNTRY\"}"), 400, "VALUATION_INPUT");
        refused(estimate(id, "{\"district\":\"\",\"scope\":\"DISTRICT\"}"), 400, "VALUATION_INPUT");
        estimate(id, "{\"surface\":\"grand\"}").andExpect(status().isBadRequest());
        assertThat(count(id)).isZero();

        // Le quartier vidé par l'agent : l'estimation se fait à l'échelle de la ville.
        estimate(id, "{\"district\":\"\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("CITY"))
                .andExpect(jsonPath("$.reliability").value("LOW"));
    }

    /**
     * CA-AGT-047, côté route : module fermé, 403 sur les trois routes. Agent IA éteint : on
     * n'estime plus (409) mais la dernière estimation se lit. Lecture seule : on lit, on n'estime
     * pas (402).
     */
    @Test
    void aClosedModuleRefusesAndAnAgentOffOrAReadOnlyAgencyOnlyReads() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 3);
        long valuationId = json(estimate(id, "{}")).get("id").asLong();

        agencies.moduleOff(A, Feature.MODULE_AGENT_VALUATION);
        try {
            refused(estimate(id, "{}"), 403, "FEATURE_DISABLED");
            refused(page(A, "u-admin", "ADMIN", id), 403, "FEATURE_DISABLED");
            refused(read(A, "u-admin", "ADMIN", valuationId), 403, "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        }

        agent(false);
        try {
            refused(estimate(id, "{}"), 409, "AGENT_OFF");
            page(A, "u-admin", "ADMIN", id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.running").value(false))
                    .andExpect(jsonPath("$.latest.id").value((int) valuationId));
            read(A, "u-admin", "ADMIN", valuationId).andExpect(status().isOk());
        } finally {
            agent(true);
        }

        agencies.readOnly(A);
        try {
            refused(estimate(id, "{}"), 402, "SUBSCRIPTION_READ_ONLY");
            page(A, "u-admin", "ADMIN", id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.running").value(false))
                    .andExpect(jsonPath("$.latest.id").value((int) valuationId));
        } finally {
            agencies.active(A);
        }
        assertThat(count(id)).isEqualTo(1);
    }

    // ── Carte de l'écran Agents IA ────────────────────────────────────────────

    /**
     * Estimations demandées et estimations sans chiffre, sur 7 jours ; aucun PDF n'a été produit.
     */
    @Test
    void theAgentCardCountsValuationsAndThoseWithoutAFigure() throws Exception {
        long id = subject(AGENT_1);
        rivals("Maârif", 2);
        rivals("Gauthier", 1);
        estimate(id, "{}").andExpect(status().isCreated());
        estimate(id, "{\"scope\":\"CITY\"}").andExpect(status().isCreated());
        Map<String, Object> figures = new HashMap<>();

        JsonNode agents =
                json(
                        mockMvc.perform(
                                        get("/api/v1/agents")
                                                .header(TENANT_HEADER, A)
                                                .with(asUser(A, "u-admin", "ADMIN")))
                                .andExpect(status().isOk()));
        for (JsonNode card : agents.get("agents")) {
            if ("VALUATION".equals(card.get("key").asText())) {
                for (JsonNode f : card.get("figures")) {
                    figures.put(
                            f.get("code").asText(),
                            f.get("value").isNull() ? null : f.get("value").asLong());
                }
            }
        }

        assertThat(figures)
                .containsEntry("VALUATIONS", 2L)
                .containsEntry("VALUATIONS_WITHOUT_FIGURE", 1L)
                .containsEntry("VALUATION_PDFS", 0L);
        assertThat(valuations.count()).isEqualTo(2);
    }

    /**
     * CA-AGT-071 : le module ouvert par défaut n'allume rien. L'agence B n'a aucune ligne {@code
     * feature_flag} pour l'estimation et n'a rien réglé : la carte existe, éteinte ; estimer répond
     * 409 {@code AGENT_OFF} et rien n'est calculé, jusqu'au clic de son administrateur.
     */
    @Test
    void theOpenModuleSwitchesNothingOnUntilTheAdminDoes() throws Exception {
        long id = rival("Maârif", 80, 1_200_000);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM feature_flag WHERE org_id = ? AND"
                                        + " feature_key = 'module.agent.valuation'",
                                Long.class,
                                B))
                .isZero();
        String valuationsOfB = "SELECT COUNT(*) FROM valuation WHERE org_id = ?";

        mockMvc.perform(
                        get("/api/v1/agents")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "u-b-admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[2].key").value("VALUATION"))
                .andExpect(jsonPath("$.agents[2].state").value("OFF"))
                .andExpect(jsonPath("$.agents[2].enabled").value(false))
                .andExpect(jsonPath("$.agents[2].blockers").value(hasSize(0)));
        refused(estimate(B, "u-b-agent", "AGENT", id, "{}"), 409, "AGENT_OFF");
        page(B, "u-b-agent", "AGENT", id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(false))
                .andExpect(jsonPath("$.latest").value(nullValue()));
        assertThat(jdbc.queryForObject(valuationsOfB, Long.class, B)).isZero();

        // L'agent de l'agence ne l'allume pas : seul son administrateur le fait.
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "u-b-agent", "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isForbidden());
        refused(estimate(B, "u-b-agent", "AGENT", id, "{}"), 409, "AGENT_OFF");

        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, "u-b-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isOk());
        estimate(B, "u-b-agent", "AGENT", id, "{}").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject(valuationsOfB, Long.class, B)).isEqualTo(1);
    }
}
