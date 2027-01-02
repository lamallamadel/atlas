package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.Plan;
import com.example.backend.brain.BrainClientService;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 4.3, première demande : le repère de prix du particulier et l'estimation de l'agence
 * lisent les mêmes annonces comparables (EX-AGT-094, R-AGT-29), et l'annonce d'un particulier y
 * compte, réduite comme celle d'une autre agence (EX-AGT-096, D-AGT-13).
 *
 * <p>Ces tests ne portent que sur des lectures et sur le calcul déjà couvert par {@link
 * ValuationBackendE2ETest} : les cas d'une route d'écriture (corps refusé, autre agence, agent
 * limité, lecture seule, module coupé, rejeu) y sont, ils ne changent pas ici.
 */
@BackendE2ETest
class SharedComparablesBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-CMP-A";
    private static final String B = "ORG-CMP-B";
    private static final String OWNER = "ORG-CMP-OWNER";
    private static final String OWNER_NAME = "Nadia Bennani";
    private static final String B_TITLE = "Appartement de Rivale Immo";

    @Autowired private AgencyStates agencies;
    @Autowired private OrganizationRepository organizations;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @MockitoBean private BrainClientService brain;

    /**
     * Le niveau d'une agence est gardé 30 secondes en mémoire, hors transaction : retour à l'essai.
     */
    @AfterEach
    void backToTheTrial() {
        agencies.active(A);
    }

    @BeforeEach
    void agenciesAndAnOwner() throws Exception {
        agencies.active(A);
        agencies.active(B);
        agencies.moduleOn(A, Feature.MODULE_AGENT_VALUATION);
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":true}"))
                .andExpect(status().isOk());
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(OWNER);
        o.setOrgType(OrganizationEntity.TYPE_OWNER);
        o.setDisplayName(OWNER_NAME);
        organizations.saveAndFlush(o);
    }

    // ── Gestes ────────────────────────────────────────────────────────────────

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

    /** Le bien de l'agence : ni étage, ni état, donc aucune correction (CA-AGT-069). */
    private long subject() throws Exception {
        AnnonceCreateRequest r = flat("Maârif", 100, 1_500_000);
        r.setFloor(null);
        r.setPropertyCondition(null);
        // Non publié : il ne sert de comparable à personne.
        return created(A, r);
    }

    private long created(String orgId, AnnonceCreateRequest r) throws Exception {
        return json(mockMvc.perform(
                                post("/api/v1/annonces")
                                        .header(TENANT_HEADER, orgId)
                                        .with(asUser(orgId, "u-agent", "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(r)))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private long published(String orgId, AnnonceCreateRequest r) throws Exception {
        long id = created(orgId, r);
        mockMvc.perform(
                        post("/api/v1/annonces/{id}/transitions", id)
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"transitionCode\":\"ANN_T_PUBLISH\"}"))
                .andExpect(status().isOk());
        return id;
    }

    /** Annonce de l'agence B, publiée. */
    private long rival(AnnonceCreateRequest r) throws Exception {
        r.setTitle(B_TITLE);
        return published(B, r);
    }

    /** Bien du particulier : un appartement à vendre de 100 m² à Casablanca, Maârif. */
    private long ownerProperty(String title) throws Exception {
        Map<String, Object> property = new HashMap<>();
        property.put("title", title);
        property.put("propertyType", "Appartement");
        property.put("transactionType", "SALE");
        property.put("city", "Casablanca");
        property.put("district", "Maârif");
        property.put("surface", 100);
        return json(mockMvc.perform(
                                post("/api/v1/owner/properties")
                                        .header(TENANT_HEADER, OWNER)
                                        .with(asUser(OWNER, "u-nadia", "OWNER"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(property)))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    /**
     * Annonce que le particulier rédige pour son bien, puis publiée. La publication d'un
     * particulier passe par la modération, hors du sujet : le statut est écrit en base. L'annonce a
     * la forme que lui donne l'espace du particulier : pas de quartier, le quartier du bien dans
     * l'adresse.
     */
    private long ownerListing(long propertyId, long price) throws Exception {
        Map<String, Object> listing = new HashMap<>();
        listing.put("title", "Appartement lumineux au Maârif, proche du tramway");
        listing.put(
                "description",
                "Trois pièces de 100 m² au deuxième étage, cuisine équipée, parking en sous-sol,"
                        + " proche des écoles et des commerces.");
        listing.put("price", price);
        long id =
                json(mockMvc.perform(
                                        put("/api/v1/owner/properties/{id}/annonce", propertyId)
                                                .header(TENANT_HEADER, OWNER)
                                                .with(asUser(OWNER, "u-nadia", "OWNER"))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(listing)))
                                .andExpect(status().isOk()))
                        .get("id")
                        .asLong();
        fresh();
        jdbc.update("UPDATE annonce SET status = 'PUBLISHED' WHERE id = ?", id);
        entityManager.clear();
        return id;
    }

    private ResultActions reference(long propertyId) throws Exception {
        return mockMvc.perform(
                get("/api/v1/owner/properties/{id}/price-reference", propertyId)
                        .header(TENANT_HEADER, OWNER)
                        .with(asUser(OWNER, "u-nadia", "OWNER")));
    }

    private ResultActions estimate(long annonceId) throws Exception {
        return mockMvc.perform(
                post("/api/v1/annonces/{id}/valuations", annonceId)
                        .header(TENANT_HEADER, A)
                        .with(asUser(A, "u-admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private void fresh() {
        entityManager.flush();
        entityManager.clear();
    }

    // ── Tests ─────────────────────────────────────────────────────────────────

    /**
     * CA-AGT-069 : pour un bien de mêmes type, transaction, ville, quartier et surface, sans
     * correction, le repère de prix du particulier et l'estimation de l'agence rendent les mêmes
     * trois montants et le même nombre d'annonces. Une annonce de 13 mois et une annonce en euros
     * sont écartées des deux côtés ; une annonce qui ne porte le quartier que dans son champ
     * quartier, une annonce dont le type est écrit par son code et une annonce qui n'a le quartier
     * que dans son adresse sont gardées des deux côtés.
     */
    @Test
    void theOwnerReferenceAndTheAgencyValuationReadTheSameComparables() throws Exception {
        long propertyId = ownerProperty("Appartement de Nadia");
        long subject = subject();

        // Cinq annonces de B qui ne portent le quartier que dans leur champ quartier.
        for (int i = 0; i < 5; i++) {
            rival(flat("Maârif", 100, 1_000_000L + i * 100_000L));
        }
        AnnonceCreateRequest coded = flat("Maârif", 100, 1_500_000);
        coded.setCategory("APARTMENT");
        rival(coded);
        AnnonceCreateRequest byAddress = flat(null, 100, 1_600_000);
        byAddress.setAddress("Maârif");
        rival(byAddress);

        long old = rival(flat("Maârif", 100, 9_000_000));
        AnnonceCreateRequest euros = flat("Maârif", 100, 9_000_000);
        euros.setCurrency("EUR");
        rival(euros);
        rival(flat("Gauthier", 100, 9_000_000));
        AnnonceCreateRequest villa = flat("Maârif", 100, 9_000_000);
        villa.setCategory("Villa");
        rival(villa);
        fresh();
        jdbc.update(
                "UPDATE annonce SET updated_at = ? WHERE id = ?",
                LocalDateTime.now().minusMonths(13),
                old);
        entityManager.clear();

        JsonNode valuation = json(estimate(subject).andExpect(status().isCreated()));
        JsonNode owner = json(reference(propertyId).andExpect(status().isOk()));

        assertThat(valuation.get("scope").asText()).isEqualTo("DISTRICT");
        assertThat(valuation.get("comparablesCount").asInt()).isEqualTo(7);
        assertThat(valuation.get("low").asLong()).isEqualTo(1_150_000);
        assertThat(valuation.get("median").asLong()).isEqualTo(1_300_000);
        assertThat(valuation.get("high").asLong()).isEqualTo(1_450_000);

        assertThat(owner.get("available").asBoolean()).isTrue();
        assertThat(owner.get("scope").asText()).isEqualTo("DISTRICT");
        assertThat(owner.get("area").asText()).isEqualTo("Maârif");
        assertThat(owner.get("comparables").asInt())
                .isEqualTo(valuation.get("comparablesCount").asInt());
        assertThat(owner.get("low").asLong()).isEqualTo(valuation.get("low").asLong());
        assertThat(owner.get("mid").asLong()).isEqualTo(valuation.get("median").asLong());
        assertThat(owner.get("high").asLong()).isEqualTo(valuation.get("high").asLong());
    }

    /**
     * Les deux différences voulues restent (R-AGT-29) : sous trois annonces dans le quartier, le
     * repère de prix passe seul à la ville, l'estimation ne donne aucun chiffre tant que l'agent
     * n'élargit pas ; le repère ne porte ni correction, ni fiabilité.
     */
    @Test
    void theOwnerReferenceStillWidensToTheCityByItself() throws Exception {
        long propertyId = ownerProperty("Appartement de Nadia");
        long subject = subject();
        rival(flat("Maârif", 100, 1_000_000));
        rival(flat("Gauthier", 100, 1_200_000));
        rival(flat("Bourgogne", 100, 1_400_000));

        JsonNode owner = json(reference(propertyId).andExpect(status().isOk()));
        assertThat(owner.get("available").asBoolean()).isTrue();
        assertThat(owner.get("scope").asText()).isEqualTo("CITY");
        assertThat(owner.get("comparables").asInt()).isEqualTo(3);
        assertThat(owner.get("mid").asLong()).isEqualTo(1_200_000);
        assertThat(owner.has("reliability")).isFalse();
        assertThat(owner.has("corrections")).isFalse();

        estimate(subject)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.scope").value("DISTRICT"))
                .andExpect(jsonPath("$.comparablesCount").value(1))
                .andExpect(jsonPath("$.median").doesNotExist());
    }

    /**
     * CA-AGT-070 : l'annonce publiée par un particulier compte parmi les comparables de l'agence.
     * Il n'en sort que le quartier, la surface et le prix au m² : ni le nom du particulier, ni
     * l'identifiant de son annonce, ni son titre. Un texte de l'IA qui cite son nom est écarté.
     */
    @Test
    void anOwnersAnnonceIsAComparableAndHisNameIsRefusedInThePitch() throws Exception {
        long propertyId = ownerProperty("Appartement de Nadia");
        long ownerAnnonce = ownerListing(propertyId, 1_250_000);
        long subject = subject();
        rival(flat("Maârif", 100, 1_000_000));
        rival(flat("Maârif", 100, 1_500_000));

        // L'IA de l'estimation n'est pas donnée pendant l'essai (EX-AGT-128) : l'agence paie.
        agencies.paying(A, Plan.AGENCE);
        agencies.aiOn(A);
        fresh();
        agencies.trialPassed(A, "VALUATION");
        mockMvc.perform(
                        put("/api/v1/agents/valuation")
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"ai\":true}"))
                .andExpect(status().isOk());
        when(brain.writeValuationPitch(any()))
                .thenReturn(
                        Optional.of(
                                "Ce bien se situe dans la fourchette du quartier, comme celui de "
                                        + OWNER_NAME.toLowerCase()
                                        + " publié récemment."));

        ResultActions done = estimate(subject);

        done.andExpect(status().isCreated())
                .andExpect(jsonPath("$.comparablesCount").value(3))
                .andExpect(jsonPath("$.median").value(1_250_000))
                .andExpect(jsonPath("$.comparables[1].district").value("Maârif"))
                .andExpect(jsonPath("$.comparables[1].surface").value(100.0))
                .andExpect(jsonPath("$.comparables[1].pricePerM2").value(12_500))
                .andExpect(jsonPath("$.comparables[1].own").value(false))
                .andExpect(jsonPath("$.comparables[1].annonceId").doesNotExist())
                .andExpect(jsonPath("$.comparables[1].title").doesNotExist())
                .andExpect(jsonPath("$.pitchByAi").value(false))
                .andExpect(jsonPath("$.pitchRejection").value("ADVERTISER"));
        String body = done.andReturn().getResponse().getContentAsString();
        assertThat(body)
                .doesNotContain(OWNER)
                .doesNotContain(OWNER_NAME)
                .doesNotContain("Appartement lumineux au Maârif");
        long valuationId = json(done).get("id").asLong();
        fresh();
        String kept =
                jdbc.queryForObject(
                        "SELECT CAST(comparables AS VARCHAR) FROM valuation WHERE id = ?",
                        String.class,
                        valuationId);
        assertThat(kept)
                .doesNotContain(OWNER)
                .doesNotContain(OWNER_NAME)
                .doesNotContain(String.valueOf(ownerAnnonce))
                .doesNotContain("Appartement lumineux au Maârif");

        // Le particulier, lui, ne compte pas sa propre annonce dans son repère de prix.
        JsonNode owner = json(reference(propertyId).andExpect(status().isOk()));
        assertThat(owner.get("available").asBoolean()).isFalse();
        assertThat(owner.get("comparables").asInt()).isEqualTo(2);
    }
}
