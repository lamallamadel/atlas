package com.example.backend.valuation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainClientService;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.owner.OtpSender;
import com.example.backend.owner.OwnerDirectory;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-33, lot 4.3, deuxième demande : une agence estime le bien d'une demande de mandat d'un
 * particulier, avant toute annonce (EX-AGT-091), reprend la fourchette dans sa proposition
 * (EX-AGT-092), et le particulier n'en lit que la fourchette et la mention (EX-AGT-093, R-AGT-30).
 * L'estimation ne garde rien du particulier et reste à l'agence (EX-AGT-095).
 *
 * <p>Agences A et B vérifiées à Casablanca, U non vérifiée. La demande est directe, adressée à A :
 * B ne peut pas la lire.
 *
 * <p>Cas d'une route d'écriture sans objet ici : « agent limité à ses dossiers ». Une demande de
 * mandat n'a pas d'agent attitré, tout membre de terrain de l'agence la lit dans la bourse aux
 * mandats ; il n'y a donc pas de demande « d'un collègue ». Le test {@link
 * #aLimitedAgentEstimatesLikeAnyMember} le tient.
 */
@BackendE2ETest
class ValuationMandateRequestBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-VMR-A";
    private static final String B = "ORG-VMR-B";
    private static final String U = "ORG-VMR-U";
    private static final String OWNER = "OWN-vmr0000001";
    private static final String OWNER_USER = "kc-owner-vmr";
    private static final String OWNER_NAME = "Nadia Bennani";
    private static final String OWNER_PHONE = "+212661000777";
    private static final String OWNER_STREET = "47 rue Ibnou Majid";
    private static final String LAND_TITLE = "TF-88231/C";
    private static final String MENTION_FREE_BODY =
            "{\"floorBand\":\"LOW\",\"condition\":\"bon_etat\"}";

    @Autowired private AgencyStates agencies;
    @Autowired private OrganizationRepository organizations;
    @Autowired private JdbcTemplate jdbc;
    @PersistenceContext private EntityManager entityManager;

    @MockitoBean private BrainClientService brain;
    @MockitoBean private OtpSender otpSender;
    @MockitoBean private OwnerDirectory ownerDirectory;

    private final List<String> sentCodes = new ArrayList<>();
    private long propertyId;
    private long requestId;

    @BeforeEach
    void anOwnerAsksAgencyA() throws Exception {
        sentCodes.clear();
        when(otpSender.send(any(), any()))
                .thenAnswer(
                        inv -> {
                            sentCodes.add(inv.getArgument(1));
                            return "SMS";
                        });
        OrganizationEntity owner = new OrganizationEntity();
        owner.setOrgId(OWNER);
        owner.setOrgType(OrganizationEntity.TYPE_OWNER);
        owner.setDisplayName(OWNER_NAME);
        owner.setOwnerUserId(OWNER_USER);
        owner.setOwnerPhone(OWNER_PHONE);
        organizations.saveAndFlush(owner);
        agency(A, true);
        agency(B, true);
        agency(U, false);
        for (String org : List.of(A, B, U)) {
            agencies.moduleOn(org, Feature.MODULE_AGENT_VALUATION);
            agent(org, true);
        }
        propertyId =
                json(ownerJson(
                                        post("/api/v1/owner/properties"),
                                        Map.ofEntries(
                                                Map.entry("title", "Appartement Maârif"),
                                                Map.entry("transactionType", "SALE"),
                                                Map.entry("propertyType", "Appartement"),
                                                Map.entry("city", "Casablanca"),
                                                Map.entry("district", "Maârif"),
                                                Map.entry("address", OWNER_STREET),
                                                Map.entry("surface", 100.0),
                                                Map.entry("rooms", 3),
                                                Map.entry("expectedPrice", 1_600_000),
                                                Map.entry("landTitleNumber", LAND_TITLE)))
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        requestId = directRequest(propertyId, A);
        fresh();
    }

    // ── Gestes ────────────────────────────────────────────────────────────────

    private void agency(String org, boolean verified) throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(org);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence " + org);
        o.setVerified(verified);
        organizations.saveAndFlush(o);
        agencies.active(org);
        mockMvc.perform(
                        as(put("/api/v1/agency/marketplace-profile"), org, "u-admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        objectMapper.writeValueAsString(
                                                Map.of(
                                                        "displayName",
                                                        "Agence " + org,
                                                        "description",
                                                        "Agence de quartier",
                                                        "transactions",
                                                        List.of("SALE", "RENT")))))
                .andExpect(status().isOk());
        mockMvc.perform(
                        as(put("/api/v1/agency/marketplace-profile/zones"), org, "u-admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("[{\"city\":\"Casablanca\"}]"))
                .andExpect(status().isOk());
    }

    private void agent(String org, boolean on) throws Exception {
        fresh();
        mockMvc.perform(
                        as(put("/api/v1/agents/valuation"), org, "u-admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
        fresh();
    }

    private <T extends MockHttpServletRequestBuilder> T as(
            T builder, String org, String subject, String... roles) {
        builder.header(TENANT_HEADER, org).with(asUser(org, subject, roles));
        return builder;
    }

    private <T extends MockHttpServletRequestBuilder> T owner(T builder) {
        builder.header(TENANT_HEADER, OWNER).with(jwtAs(OWNER, OWNER_USER, "OWNER"));
        return builder;
    }

    private ResultActions ownerJson(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                owner(b).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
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

    private long directRequest(long property, String target) throws Exception {
        return json(ownerJson(
                                post("/api/v1/owner/mandate-requests"),
                                Map.of(
                                        "propertyId",
                                        property,
                                        "visibility",
                                        "MREQ_DIRECT",
                                        "targetAgencyOrgId",
                                        target,
                                        "mandateTypes",
                                        List.of("SIMPLE", "EXCLUSIVE")))
                        .andExpect(status().isOk()))
                .get("id")
                .asLong();
    }

    /** Un autre bien du même particulier, dans le même quartier. */
    private long flat(String title) throws Exception {
        return json(ownerJson(
                                post("/api/v1/owner/properties"),
                                Map.of(
                                        "title", title,
                                        "transactionType", "SALE",
                                        "propertyType", "Appartement",
                                        "city", "Casablanca",
                                        "district", "Maârif",
                                        "surface", 80.0))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private static String url(long request) {
        return "/api/v1/marketplace/requests/" + request + "/valuations";
    }

    private ResultActions page(String org, String subject, String role, long request)
            throws Exception {
        fresh();
        return mockMvc.perform(as(get(url(request)), org, subject, role));
    }

    private ResultActions estimate(
            String org, String subject, String role, long request, String body) throws Exception {
        fresh();
        return mockMvc.perform(
                as(post(url(request)), org, subject, role)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private ResultActions estimate(String body) throws Exception {
        return estimate(A, "u-agent", "AGENT", requestId, body);
    }

    private ResultActions read(String org, long valuationId) throws Exception {
        fresh();
        return mockMvc.perform(
                as(get("/api/v1/valuations/" + valuationId), org, "u-admin", "ADMIN"));
    }

    private long kept() {
        fresh();
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM valuation WHERE subject_kind = 'MANDATE_REQUEST'",
                Long.class);
    }

    /** Annonces publiées par B dans la ville : les comparables du bien du particulier. */
    private void rivals(String district, int count) throws Exception {
        for (int i = 0; i < count; i++) {
            AnnonceCreateRequest r = new AnnonceCreateRequest();
            r.setTitle("Appartement de Rivale Immo " + i);
            r.setDescription(
                    "Bel appartement de 3 pièces, cuisine équipée, deux chambres, parking en"
                            + " sous-sol, ascenseur et gardien, à deux pas du tramway.");
            r.setType(AnnonceType.SALE);
            r.setCategory("Appartement");
            r.setAddress("12 rue des Oliviers");
            r.setCity("Casablanca");
            r.setDistrict(district);
            r.setSurface(90.0 + 5 * i);
            r.setPrice(BigDecimal.valueOf(Math.round((90.0 + 5 * i) * (14_000 + 500L * i))));
            r.setCurrency("MAD");
            r.setFloor(2);
            r.setPropertyCondition("bon_etat");
            r.setPhotos(
                    List.of(
                            "https://cdn.example.ma/1.jpg",
                            "https://cdn.example.ma/2.jpg",
                            "https://cdn.example.ma/3.jpg"));
            long id =
                    json(mockMvc.perform(
                                            as(post("/api/v1/annonces"), B, "u-agent", "AGENT")
                                                    .contentType(MediaType.APPLICATION_JSON)
                                                    .content(objectMapper.writeValueAsString(r)))
                                    .andExpect(status().isCreated()))
                            .get("id")
                            .asLong();
            mockMvc.perform(
                            as(post("/api/v1/annonces/{id}/transitions", id), B, "u-admin", "ADMIN")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"transitionCode\":\"ANN_T_PUBLISH\"}"))
                    .andExpect(status().isOk());
        }
        fresh();
    }

    private Map<String, Object> proposal(Object low, Object high, Long valuationId) {
        Map<String, Object> body = new HashMap<>();
        body.put("mandateType", "SIMPLE");
        body.put("durationMonths", 3);
        body.put("commissionKind", "PERCENT");
        body.put("commissionValue", 2.5);
        body.put("commissionPayer", "SELLER");
        body.put("services", List.of("PHOTOS", "VISITS"));
        body.put("estimateMin", low);
        body.put("estimateMax", high);
        body.put("message", "Nous vendons au Maârif depuis dix ans.");
        if (valuationId != null) {
            body.put("valuationId", valuationId);
        }
        return body;
    }

    private ResultActions propose(String org, long request, Map<String, Object> body)
            throws Exception {
        fresh();
        return mockMvc.perform(
                as(
                                post("/api/v1/marketplace/requests/" + request + "/proposals"),
                                org,
                                "u-agent",
                                "AGENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private ResultActions ownerReads(long request) throws Exception {
        fresh();
        return mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + request)));
    }

    // ── CA-AGT-066 : estimer le bien d'une demande ────────────────────────────

    /**
     * Le bloc propose le bien tel que la demande le donne ; l'agent saisit l'étage et l'état.
     * L'estimation rend trois montants ordonnés, est gardée sans annonce, et se relit à
     * l'identique.
     */
    @Test
    void aMemberEstimatesThePropertyOfARequestItsAgencyReads() throws Exception {
        rivals("Maârif", 5);

        page(A, "u-agent", "AGENT", requestId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.readable").value(true))
                .andExpect(jsonPath("$.defaults.category").value("Appartement"))
                .andExpect(jsonPath("$.defaults.transaction").value("SALE"))
                .andExpect(jsonPath("$.defaults.city").value("Casablanca"))
                .andExpect(jsonPath("$.defaults.district").value("Maârif"))
                .andExpect(jsonPath("$.defaults.surface").value(100.0))
                .andExpect(jsonPath("$.defaults.floorBand").value(nullValue()))
                .andExpect(jsonPath("$.defaults.condition").value(nullValue()))
                .andExpect(jsonPath("$.latest").value(nullValue()))
                .andExpect(jsonPath("$.count").value(0));

        // Ce que la demande donne ne se change pas : la ville, la surface, le type et la
        // transaction envoyés ici sont ignorés.
        String created =
                estimate(
                                "{\"floorBand\":\"LOW\",\"condition\":\"bon_etat\",\"city\":\"Rabat\","
                                        + "\"surface\":500,\"category\":\"Villa\","
                                        + "\"transaction\":\"RENT\"}")
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.annonceId").value(nullValue()))
                        .andExpect(jsonPath("$.mandateRequestId").value((int) requestId))
                        .andExpect(jsonPath("$.category").value("Appartement"))
                        .andExpect(jsonPath("$.transaction").value("SALE"))
                        .andExpect(jsonPath("$.city").value("Casablanca"))
                        .andExpect(jsonPath("$.district").value("Maârif"))
                        .andExpect(jsonPath("$.surface").value(100.0))
                        .andExpect(jsonPath("$.floorBand").value("LOW"))
                        .andExpect(jsonPath("$.condition").value("bon_etat"))
                        .andExpect(jsonPath("$.scope").value("DISTRICT"))
                        .andExpect(jsonPath("$.comparablesCount").value(5))
                        .andExpect(jsonPath("$.basis").value("ASKING_PRICES"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        JsonNode v = objectMapper.readTree(created);
        assertThat(v.get("low").asLong()).isPositive().isLessThan(v.get("median").asLong());
        assertThat(v.get("median").asLong()).isLessThan(v.get("high").asLong());
        long id = v.get("id").asLong();

        // État relu : la même estimation par son numéro, et dans le bloc de la demande.
        assertThat(json(read(A, id).andExpect(status().isOk()))).isEqualTo(v);
        assertThat(
                        json(page(A, "u-admin", "ADMIN", requestId).andExpect(status().isOk()))
                                .get("latest"))
                .isEqualTo(v);
        page(A, "u-manager", "MANAGER", requestId).andExpect(jsonPath("$.count").value(1));
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM valuation WHERE id = ?", id);
        assertThat(row.get("ANNONCE_ID")).isNull();
        assertThat(row.get("SUBJECT_KIND")).isEqualTo("MANDATE_REQUEST");
        assertThat(((Number) row.get("MANDATE_REQUEST_ID")).longValue()).isEqualTo(requestId);
        assertThat(row.get("ORG_ID")).isEqualTo(A);
        // L'agent IA travaille sans IA générative : aucun modèle n'a rien reçu du particulier.
        verifyNoInteractions(brain);
    }

    /** Sans quartier ni surface dans la demande, l'agent les complète ; sinon 400. */
    @Test
    void whatTheRequestLacksIsCompletedByTheAgent() throws Exception {
        rivals("Maârif", 4);
        long bare =
                json(ownerJson(
                                        post("/api/v1/owner/properties"),
                                        Map.of(
                                                "title", "Appartement sans surface",
                                                "transactionType", "SALE",
                                                "propertyType", "Appartement",
                                                "city", "Casablanca"))
                                .andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        long request = directRequest(bare, A);

        refused(estimate(A, "u-agent", "AGENT", request, "{}"), 400, "VALUATION_INPUT");
        estimate(A, "u-agent", "AGENT", request, "{\"surface\":80,\"district\":\"Maârif\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.surface").value(80.0))
                .andExpect(jsonPath("$.district").value("Maârif"))
                .andExpect(jsonPath("$.comparablesCount").value(4));
        assertThat(kept()).isEqualTo(1);
    }

    /** Moins de trois comparables : une estimation sans chiffre, gardée comme pour une annonce. */
    @Test
    void tooFewComparablesKeepAnEstimationWithoutFigure() throws Exception {
        rivals("Maârif", 2);
        estimate(MENTION_FREE_BODY)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.comparablesCount").value(2))
                .andExpect(jsonPath("$.median").value(nullValue()))
                .andExpect(jsonPath("$.pitch").value(nullValue()));
        assertThat(kept()).isEqualTo(1);
    }

    // ── Refus ─────────────────────────────────────────────────────────────────

    @Test
    void anUnknownFloorConditionOrZoneIsRefusedAndKeepsNothing() throws Exception {
        rivals("Maârif", 5);
        refused(estimate("{\"floorBand\":\"ROOF\"}"), 400, "VALUATION_INPUT");
        refused(estimate("{\"condition\":\"ruine\"}"), 400, "VALUATION_INPUT");
        refused(estimate("{\"scope\":\"COUNTRY\"}"), 400, "VALUATION_INPUT");
        assertThat(kept()).isZero();
    }

    /** Ni le comptable ni le particulier : 403, sur la lecture comme sur l'écriture. */
    @Test
    void theAccountantAndTheOwnerAreRefused() throws Exception {
        rivals("Maârif", 5);
        estimate(A, "u-compta", "ACCOUNTANT", requestId, MENTION_FREE_BODY)
                .andExpect(status().isForbidden());
        page(A, "u-compta", "ACCOUNTANT", requestId).andExpect(status().isForbidden());
        fresh();
        mockMvc.perform(owner(get(url(requestId)))).andExpect(status().isForbidden());
        mockMvc.perform(
                        owner(post(url(requestId)))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(MENTION_FREE_BODY))
                .andExpect(status().isForbidden());
        assertThat(kept()).isZero();
    }

    /**
     * L'agence B ne peut pas lire une demande adressée à A : 404, comme pour une demande qui
     * n'existe pas. Elle ne lit pas non plus l'estimation de A. Une agence non vérifiée n'entre pas
     * dans la bourse aux mandats : 403.
     */
    @Test
    void anAgencyThatCannotReadTheRequestGetsNothing() throws Exception {
        rivals("Maârif", 5);
        long id =
                json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()))
                        .get("id")
                        .asLong();

        String other =
                estimate(B, "u-admin", "ADMIN", requestId, MENTION_FREE_BODY)
                        .andExpect(status().isNotFound())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String unknown =
                estimate(B, "u-admin", "ADMIN", 999_999_999L, MENTION_FREE_BODY)
                        .andExpect(status().isNotFound())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(objectMapper.readTree(other).get("detail"))
                .isEqualTo(objectMapper.readTree(unknown).get("detail"));
        page(B, "u-admin", "ADMIN", requestId).andExpect(status().isNotFound());
        read(B, id).andExpect(status().isNotFound());

        refused(
                estimate(U, "u-admin", "ADMIN", requestId, MENTION_FREE_BODY),
                403,
                "AGENCY_NOT_VERIFIED");
        refused(page(U, "u-admin", "ADMIN", requestId), 403, "AGENCY_NOT_VERIFIED");
        assertThat(kept()).isEqualTo(1);
    }

    /** Une demande n'a pas d'agent attitré : l'agent limité à ses dossiers l'estime aussi. */
    @Test
    void aLimitedAgentEstimatesLikeAnyMember() throws Exception {
        rivals("Maârif", 5);
        long first =
                json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()))
                        .get("id")
                        .asLong();
        mockMvc.perform(
                        as(put("/api/v1/team/settings"), A, "u-admin", "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());

        estimate(A, "u-agent-2", "AGENT", requestId, MENTION_FREE_BODY)
                .andExpect(status().isCreated());
        fresh();
        mockMvc.perform(as(get("/api/v1/valuations/" + first), A, "u-agent-2", "AGENT"))
                .andExpect(status().isOk());
        assertThat(kept()).isEqualTo(2);
    }

    /**
     * Lecture seule : 402. L'un des deux modules coupé : 403 {@code FEATURE_DISABLED}. Agent IA
     * éteint : on n'estime plus (409), la dernière estimation se lit encore.
     */
    @Test
    void aReadOnlyAgencyAClosedModuleOrAnAgentOffDoNotEstimate() throws Exception {
        rivals("Maârif", 5);
        long id =
                json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()))
                        .get("id")
                        .asLong();

        for (Feature module :
                List.of(Feature.MODULE_AGENT_VALUATION, Feature.MODULE_MANDATE_MARKETPLACE)) {
            agencies.moduleOff(A, module);
            try {
                refused(estimate(MENTION_FREE_BODY), 403, "FEATURE_DISABLED");
                refused(page(A, "u-admin", "ADMIN", requestId), 403, "FEATURE_DISABLED");
            } finally {
                agencies.moduleOn(A, module);
            }
        }

        agent(A, false);
        try {
            refused(estimate(MENTION_FREE_BODY), 409, "AGENT_OFF");
            page(A, "u-admin", "ADMIN", requestId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.running").value(false))
                    .andExpect(jsonPath("$.latest.id").value((int) id));
        } finally {
            agent(A, true);
        }

        agencies.readOnly(A);
        try {
            refused(estimate(MENTION_FREE_BODY), 402, "SUBSCRIPTION_READ_ONLY");
            page(A, "u-admin", "ADMIN", requestId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.latest.id").value((int) id));
        } finally {
            agencies.active(A);
        }
        assertThat(kept()).isEqualTo(1);
    }

    /** Rejeu : deux demandes identiques gardent deux estimations, comme pour une annonce. */
    @Test
    void twoIdenticalRequestsKeepTwoEstimations() throws Exception {
        rivals("Maârif", 5);
        ObjectNode first =
                (ObjectNode) json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()));
        ObjectNode second =
                (ObjectNode) json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()));

        assertThat(second.get("id").asLong()).isNotEqualTo(first.get("id").asLong());
        first.remove(List.of("id", "createdAt"));
        second.remove(List.of("id", "createdAt"));
        assertThat(second).isEqualTo(first);
        assertThat(kept()).isEqualTo(2);
        page(A, "u-admin", "ADMIN", requestId).andExpect(jsonPath("$.count").value(2));
    }

    // ── CA-AGT-067 et 068 : la proposition ────────────────────────────────────

    /**
     * Tant que la proposition n'est pas envoyée, le particulier ne lit rien. Envoyée avec la basse
     * et la haute du calcul, il lit les deux montants et sait qu'ils viennent du calcul ; rien
     * d'autre de l'estimation ne lui parvient.
     */
    @Test
    void theRangeOfTheCalculationReachesTheOwnerOnlyThroughTheProposal() throws Exception {
        rivals("Maârif", 5);
        JsonNode v = json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()));
        long low = v.get("low").asLong();
        long high = v.get("high").asLong();

        ownerReads(requestId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.proposals.length()").value(0));

        propose(A, requestId, proposal(low, high, v.get("id").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myProposal.estimateMin").value((double) low))
                .andExpect(jsonPath("$.myProposal.estimateMax").value((double) high))
                .andExpect(jsonPath("$.myProposal.estimateFromCalculation").value(true));

        String read =
                ownerReads(requestId)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.proposals.length()").value(1))
                        .andExpect(jsonPath("$.proposals[0].estimateMin").value((double) low))
                        .andExpect(jsonPath("$.proposals[0].estimateMax").value((double) high))
                        .andExpect(jsonPath("$.proposals[0].estimateFromCalculation").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(read)
                .doesNotContain("valuationId")
                .doesNotContain("comparables")
                .doesNotContain("reliability")
                .doesNotContain("pricePerM2")
                .doesNotContain("pitch")
                .doesNotContain(v.get("pitch").asText())
                .doesNotContain(String.valueOf(v.get("median").asLong()));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT estimate_from_valuation FROM mandate_proposal WHERE"
                                        + " request_id = ?",
                                Boolean.class,
                                requestId))
                .isTrue();
    }

    /**
     * Un montant changé par l'agent, ou une estimation sans chiffre : la proposition part avec les
     * montants de l'agent, sans la mention du calcul.
     */
    @Test
    void aChangedAmountLeavesWithoutTheMention() throws Exception {
        rivals("Maârif", 5);
        JsonNode v = json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()));
        long low = v.get("low").asLong();
        long high = v.get("high").asLong();

        propose(A, requestId, proposal(low, high + 50_000, v.get("id").asLong()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myProposal.estimateMax").value((double) (high + 50_000)))
                .andExpect(jsonPath("$.myProposal.estimateFromCalculation").value(false));
        ownerReads(requestId)
                .andExpect(jsonPath("$.proposals[0].estimateMin").value((double) low))
                .andExpect(jsonPath("$.proposals[0].estimateMax").value((double) (high + 50_000)))
                .andExpect(jsonPath("$.proposals[0].estimateFromCalculation").value(false));
    }

    /**
     * Sans estimation désignée, la proposition est celle d'avant : montants saisis, sans mention.
     */
    @Test
    void aProposalTypedByHandCarriesNoMention() throws Exception {
        propose(A, requestId, proposal(1_400_000, 1_550_000, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myProposal.estimateFromCalculation").value(false));
        ownerReads(requestId)
                .andExpect(jsonPath("$.proposals[0].estimateFromCalculation").value(false));
    }

    /**
     * Une estimation qui n'est pas celle de l'agence pour cette demande est refusée, avec la même
     * réponse qu'elle existe ailleurs ou nulle part, et aucune proposition n'est gardée.
     */
    @Test
    void anEstimationOfAnotherRequestOrAgencyIsRefused() throws Exception {
        rivals("Maârif", 5);
        // Une estimation de A, mais d'une autre demande.
        long otherRequest = directRequest(flat("Deuxième appartement"), A);
        JsonNode elsewhere =
                json(
                        estimate(A, "u-agent", "AGENT", otherRequest, MENTION_FREE_BODY)
                                .andExpect(status().isCreated()));
        // Une estimation de cette ville, mais de B, sur une demande adressée à B.
        long toB = directRequest(flat("Troisième appartement"), B);
        JsonNode ofB =
                json(
                        estimate(B, "u-agent", "AGENT", toB, MENTION_FREE_BODY)
                                .andExpect(status().isCreated()));

        List<String> answers = new ArrayList<>();
        for (JsonNode foreign : List.of(elsewhere, ofB)) {
            answers.add(
                    refused(
                                    propose(
                                            A,
                                            requestId,
                                            proposal(
                                                    foreign.get("low").asLong(),
                                                    foreign.get("high").asLong(),
                                                    foreign.get("id").asLong())),
                                    400,
                                    "ESTIMATE_INVALID")
                            .andReturn()
                            .getResponse()
                            .getContentAsString());
        }
        answers.add(
                refused(
                                propose(A, requestId, proposal(1_400_000, 1_550_000, 999_999_999L)),
                                400,
                                "ESTIMATE_INVALID")
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
        assertThat(answers.stream().map(this::detail).distinct()).hasSize(1);
        fresh();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM mandate_proposal WHERE request_id = ?",
                                Long.class,
                                requestId))
                .isZero();
    }

    private String detail(String body) {
        try {
            return objectMapper.readTree(body).get("detail").asText();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ── CA-AGT-068 : rien du particulier, et l'estimation reste à l'agence ────

    /**
     * La ligne gardée ne porte ni nom, ni téléphone, ni adresse, ni titre foncier. La demande
     * retirée, puis le compte du particulier supprimé, l'agence relit son estimation à l'identique,
     * sans lien vers la demande.
     */
    @Test
    void theKeptEstimationCarriesNothingOfTheOwnerAndOutlivesTheRequest() throws Exception {
        rivals("Maârif", 5);
        ObjectNode v =
                (ObjectNode) json(estimate(MENTION_FREE_BODY).andExpect(status().isCreated()));
        long id = v.get("id").asLong();

        fresh();
        String row = jdbc.queryForMap("SELECT * FROM valuation WHERE id = ?", id).toString();
        assertThat(row)
                .doesNotContain(OWNER_NAME)
                .doesNotContain("Bennani")
                .doesNotContain(OWNER_PHONE)
                .doesNotContain(OWNER_PHONE.substring(4))
                .doesNotContain(OWNER_STREET)
                .doesNotContain(LAND_TITLE)
                .doesNotContain(OWNER)
                .doesNotContain(OWNER_USER);
        assertThat(v.toString())
                .doesNotContain(OWNER_NAME)
                .doesNotContain(OWNER_STREET)
                .doesNotContain(LAND_TITLE)
                .doesNotContain(OWNER);

        // Demande retirée : l'estimation se relit, sans lien.
        ObjectNode withoutLink = v.deepCopy();
        withoutLink.putNull("mandateRequestId");
        mockMvc.perform(owner(post("/api/v1/owner/mandate-requests/" + requestId + "/cancel")))
                .andExpect(status().isOk());
        assertThat(json(read(A, id).andExpect(status().isOk()))).isEqualTo(withoutLink);

        // Compte supprimé : la demande disparaît, l'estimation reste.
        mockMvc.perform(owner(post("/api/v1/owner/account/deletion/start")))
                .andExpect(status().isOk());
        ownerJson(
                        post("/api/v1/owner/account/deletion"),
                        Map.of("code", sentCodes.get(sentCodes.size() - 1)))
                .andExpect(status().isNoContent());
        fresh();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM mandate_request WHERE id = ?",
                                Long.class,
                                requestId))
                .isZero();
        Map<String, Object> after = jdbc.queryForMap("SELECT * FROM valuation WHERE id = ?", id);
        assertThat(after.get("MANDATE_REQUEST_ID")).isNull();
        assertThat(after.get("SUBJECT_KIND")).isEqualTo("MANDATE_REQUEST");
        assertThat(json(read(A, id).andExpect(status().isOk()))).isEqualTo(withoutLink);
        // L'avis de valeur se prépare encore : il ne dépend pas de la demande.
        fresh();
        mockMvc.perform(as(get("/api/v1/valuations/" + id + "/pdf"), A, "u-admin", "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.annonceTitle").value(nullValue()))
                .andExpect(jsonPath("$.valuation.id").value((int) id));
    }
}
