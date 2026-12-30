package com.example.backend.mandate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.MandateRequestEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.event.MandateAnnoncePublishedEvent;
import com.example.backend.owner.OtpSender;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateRequestRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Cas d'usage n°1, lot B : bourse aux mandats, critères PB-1 à PB-8 (spec 13 § 13).
 *
 * <p>Agences : A et B vérifiées à Tanger, R vérifiée à Rabat, U non vérifiée à Tanger.
 */
@BackendE2ETest
class MandateMarketplaceBackendE2ETest extends BaseBackendE2ETest {

    private static final String OWNER = "OWN-mkt0000001";
    private static final String OWNER_PHONE = "+212661000333";
    private static final String A = "ORG-MKT-A";
    private static final String B = "ORG-MKT-B";
    private static final String R = "ORG-MKT-R";
    private static final String U = "ORG-MKT-U";

    @Autowired private OrganizationRepository organizations;
    @Autowired private jakarta.persistence.EntityManager entityManager;
    @Autowired private MandateRequestRepository requests;
    @Autowired private AnnonceRepository annonces;
    @Autowired private DossierRepository dossiers;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private AgencyStates agencyStates;

    @MockitoBean private OtpSender otpSender;

    private final List<String> sentCodes = new ArrayList<>();
    private Long propertyId;

    @BeforeEach
    void setUp() throws Exception {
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
        owner.setDisplayName("Nadia I.");
        owner.setOwnerUserId("kc-owner-mkt");
        owner.setOwnerPhone(OWNER_PHONE);
        organizations.save(owner);
        agency(A, "Agence du Détroit", "Tanger", true);
        agency(B, "Tanger Immo Conseil", "Tanger", true);
        agency(R, "Rabat Habitat", "Rabat", true);
        agency(U, "Agence non vérifiée", "Tanger", false);
        propertyId = createProperty();
    }

    @AfterEach
    void tearDown() {
        com.example.backend.util.TenantContext.clear();
    }

    // ------------------------------------------------------------------ helpers

    private void agency(String org, String name, String city, boolean verified) throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(org);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(org);
        o.setVerified(verified);
        organizations.save(o);
        json(
                        as(put("/api/v1/agency/marketplace-profile"), org, "admin-" + org, "ADMIN"),
                        Map.of(
                                "displayName",
                                name,
                                "description",
                                "Agence de quartier",
                                "transactions",
                                List.of("SALE", "RENT")))
                .andExpect(status().isOk());
        json(
                        as(
                                put("/api/v1/agency/marketplace-profile/zones"),
                                org,
                                "admin-" + org,
                                "ADMIN"),
                        List.of(Map.of("city", city)))
                .andExpect(status().isOk());
    }

    private <T extends MockHttpServletRequestBuilder> T as(
            T builder, String org, String subject, String... roles) {
        builder.header(TENANT_HEADER, org).header(CORRELATION_ID_HEADER, "mkt-test");
        builder.with(jwtAs(org, subject, roles));
        return builder;
    }

    private <T extends MockHttpServletRequestBuilder> T owner(T builder) {
        return as(builder, OWNER, "kc-owner-mkt", "OWNER");
    }

    /** Agent d'une agence (les agents ont aussi ROLE_PRO). */
    private <T extends MockHttpServletRequestBuilder> T agent(T builder, String org) {
        return as(builder, org, "agent-" + org, "AGENT", "PRO");
    }

    private ResultActions json(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private Long createProperty() throws Exception {
        return read(json(
                                owner(post("/api/v1/owner/properties")),
                                Map.of(
                                        "title", "Appartement Malabata",
                                        "transactionType", "SALE",
                                        "propertyType", "Appartement",
                                        "city", "Tanger",
                                        "district", "Malabata",
                                        "address", "12 rue des Oliviers, 3e étage",
                                        "surface", 92.0,
                                        "rooms", 3,
                                        "expectedPrice", 1450000))
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    private Long openRequest(List<String> types) throws Exception {
        return read(json(
                                owner(post("/api/v1/owner/mandate-requests")),
                                Map.of(
                                        "propertyId",
                                        propertyId,
                                        "visibility",
                                        "MREQ_OPEN_MARKET",
                                        "mandateTypes",
                                        types,
                                        "services",
                                        List.of("PHOTOS", "VISITS"),
                                        "message",
                                        "Vente sous 3 mois. Joignable au 0661000333.",
                                        "commissionNote",
                                        "À discuter au 0661000444",
                                        "availability",
                                        "Le soir, nadia.essai@example.com"))
                        .andExpect(status().isOk()))
                .get("id")
                .asLong();
    }

    private Long directRequest(String target) throws Exception {
        return read(json(
                                owner(post("/api/v1/owner/mandate-requests")),
                                Map.of(
                                        "propertyId",
                                        propertyId,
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

    private Long propose(Long requestId, String org, String type) throws Exception {
        JsonNode r =
                read(
                        json(
                                        agent(
                                                post(
                                                        "/api/v1/marketplace/requests/"
                                                                + requestId
                                                                + "/proposals"),
                                                org),
                                        Map.of(
                                                "mandateType",
                                                type,
                                                "durationMonths",
                                                3,
                                                "commissionKind",
                                                "PERCENT",
                                                "commissionValue",
                                                2.5,
                                                "commissionPayer",
                                                "SELLER",
                                                "services",
                                                List.of("PHOTOS", "VISITS", "NEGOTIATION"),
                                                "estimateMin",
                                                1350000,
                                                "estimateMax",
                                                1500000,
                                                "message",
                                                "Nous vendons à Malabata depuis 10 ans. Tél. 06 98 76 54"
                                                        + " 32, pro@detroit.ma"))
                                .andExpect(status().isOk()));
        return r.get("myProposal").get("id").asLong();
    }

    private JsonNode accept(Long proposalId) throws Exception {
        mockMvc.perform(owner(post("/api/v1/owner/proposals/" + proposalId + "/accept/start")))
                .andExpect(status().isOk());
        String code = sentCodes.get(sentCodes.size() - 1);
        return read(
                json(
                                owner(post("/api/v1/owner/proposals/" + proposalId + "/accept")),
                                Map.of("code", code))
                        .andExpect(status().isOk()));
    }

    private Annonce publishedAnnonce(String org, String kind, Long mandateId) {
        Annonce a =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(org)
                        .withTitle("Appartement Malabata")
                        .withType(AnnonceType.SALE)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .withCity("Tanger")
                        .withPrice(new BigDecimal("1450000"))
                        .persist();
        a.setPropertyId(propertyId);
        a.setPublisherKind(kind);
        a.setMandateId(mandateId);
        return annonces.save(a);
    }

    // ------------------------------------------------------------------ PB-1

    @Test
    void pb1_openRequestReachesVerifiedAgenciesOfTheZone_anonymised() throws Exception {
        Long id = openRequest(List.of("SIMPLE", "EXCLUSIVE"));
        // Nouvelle session : le bien n'est plus dans le cache de la session du propriétaire, il
        // se relit comme dans une vraie requête de l'agence (le filtre d'agence s'appliquait au
        // bien du propriétaire et l'agence voyait « Bien » sans type ni surface — parcours T3).
        entityManager.flush();
        entityManager.clear();

        String body =
                mockMvc.perform(agent(get("/api/v1/marketplace/requests"), A))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].id").value(id))
                        .andExpect(jsonPath("$[0].propertyType").value("Appartement"))
                        .andExpect(jsonPath("$[0].surface").value(92.0))
                        .andExpect(jsonPath("$[0].ownerName").value("Nadia I."))
                        .andExpect(jsonPath("$[0].district").value("Malabata"))
                        .andExpect(jsonPath("$[0].canPropose").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        // Ni adresse, ni téléphone (même écrit dans le message libre).
        assertThat(body)
                .doesNotContain("Oliviers")
                .doesNotContain("0661000333")
                .doesNotContain("0661000444")
                .doesNotContain("nadia.essai@example.com")
                .contains("Le soir")
                .doesNotContain(OWNER_PHONE);

        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), R))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), R))
                .andExpect(status().isNotFound());
        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), U))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ PB-2

    @Test
    void pb2_onePerAgency_andCappedPerRequest() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        MandateRequestEntity r = requests.findById(id).orElseThrow();
        r.setMaxProposals(1);
        requests.save(r);

        propose(id, A, "SIMPLE");
        json(
                        agent(post("/api/v1/marketplace/requests/" + id + "/proposals"), A),
                        Map.of("mandateType", "SIMPLE"))
                .andExpect(status().isConflict());
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), B))
                .andExpect(jsonPath("$.canPropose").value(false))
                .andExpect(
                        jsonPath("$.cannotProposeReason")
                                .value(org.hamcrest.Matchers.startsWith("REQUEST_FULL")));
    }

    // ------------------------------------------------------------------ PB-3

    @Test
    void pb3_contactsAreMaskedBothWaysUntilAcceptance() throws Exception {
        Long id = openRequest(List.of("EXCLUSIVE"));
        Long proposal = propose(id, A, "EXCLUSIVE");

        json(
                        agent(post("/api/v1/marketplace/proposals/" + proposal + "/messages"), A),
                        Map.of("body", "Appelez-moi au 06 12 34 56 78 ou agent@detroit.ma"))
                .andExpect(status().isOk());
        String ownerView =
                mockMvc.perform(owner(get("/api/v1/owner/proposals/" + proposal + "/messages")))
                        .andExpect(jsonPath("$.masked").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(ownerView)
                .contains(ContactMasker.MASK)
                .doesNotContain("06 12 34 56 78")
                .doesNotContain("agent@detroit.ma");

        json(
                        owner(post("/api/v1/owner/proposals/" + proposal + "/messages")),
                        Map.of("body", "Mon numéro : +212 661 000 333, wa.me/212661000333"))
                .andExpect(status().isOk());
        String agencyView =
                mockMvc.perform(
                                agent(
                                        get(
                                                "/api/v1/marketplace/proposals/"
                                                        + proposal
                                                        + "/messages"),
                                        A))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(agencyView).doesNotContain("661 000 333").doesNotContain("wa.me");

        // Le texte de la proposition suit la même règle ; l'agence relit le sien en entier.
        String request =
                mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + id)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(request)
                .contains("depuis 10 ans", ContactMasker.MASK)
                .doesNotContain("06 98 76 54 32")
                .doesNotContain("pro@detroit.ma");

        // Après acceptation, les coordonnées apparaissent.
        accept(proposal);
        mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + id)))
                .andExpect(
                        jsonPath("$.proposals[0].message")
                                .value(org.hamcrest.Matchers.containsString("pro@detroit.ma")));
        mockMvc.perform(agent(get("/api/v1/marketplace/proposals/" + proposal + "/messages"), A))
                .andExpect(jsonPath("$.masked").value(false))
                .andExpect(
                        jsonPath("$.messages[1].body")
                                .value(org.hamcrest.Matchers.containsString("+212 661 000 333")));
    }

    // ------------------------------------------------------------------ PB-4

    @Test
    void pb4_acceptanceByCode_createsMandateAndAgencyDossier() throws Exception {
        Long id = openRequest(List.of("SIMPLE", "EXCLUSIVE"));
        Long pa = propose(id, A, "EXCLUSIVE");
        Long pb = propose(id, B, "SIMPLE");

        mockMvc.perform(owner(post("/api/v1/owner/proposals/" + pa + "/accept/start")))
                .andExpect(status().isOk());
        json(owner(post("/api/v1/owner/proposals/" + pa + "/accept")), Map.of("code", "000000"))
                .andExpect(status().is4xxClientError());

        JsonNode mandate = accept(pa);
        assertThat(mandate.get("status").asText()).isEqualTo("MANDATE_PENDING_SIGNATURE");
        assertThat(mandate.get("mandateType").asText()).isEqualTo("EXCLUSIVE");
        // Le propriétaire ne voit pas le dossier de l'agence.
        assertThat(mandate.get("dossierId").isNull()).isTrue();
        Long mandateId = mandate.get("id").asLong();

        mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + id)))
                .andExpect(jsonPath("$.status").value("MREQ_AWARDED"))
                .andExpect(jsonPath("$.proposals[0].status").value("MPROP_ACCEPTED"))
                .andExpect(jsonPath("$.proposals[1].status").value("MPROP_DECLINED"));

        JsonNode agencyMandate =
                read(
                        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + mandateId), A))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.owner.phone").value(OWNER_PHONE))
                                .andExpect(
                                        jsonPath("$.owner.address")
                                                .value("12 rue des Oliviers, 3e étage")));
        Long dossierId = agencyMandate.get("dossierId").asLong();
        Dossier d = dossiers.findById(dossierId).orElseThrow();
        assertThat(d.getOrgId()).isEqualTo(A);
        assertThat(d.getCaseType()).isEqualTo("CRM_MANDATE_SALE");
        assertThat(d.getStatusCode()).isEqualTo("CRM_MANDATE_PENDING");
        assertThat(d.getAssignedTo()).isEqualTo("agent-" + A);
        assertThat(d.getLeadPhone()).isEqualTo(OWNER_PHONE);

        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + mandateId), B))
                .andExpect(status().isNotFound());

        // Signature déclarée, puis annonce de l'agence liée au bien.
        json(owner(post("/api/v1/owner/proposals/" + pb + "/accept/start")), Map.of())
                .andExpect(status().isConflict());
        mockMvc.perform(agent(post("/api/v1/marketplace/mandates/" + mandateId + "/annonce"), A))
                .andExpect(status().isConflict());
        mockMvc.perform(agent(post("/api/v1/marketplace/mandates/" + mandateId + "/signed"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MANDATE_ACTIVE"));
        assertThat(dossiers.findById(dossierId).orElseThrow().getStatusCode())
                .isEqualTo("CRM_MANDATE_SIGNED");
        Long annonceId =
                read(mockMvc.perform(
                                        agent(
                                                post(
                                                        "/api/v1/marketplace/mandates/"
                                                                + mandateId
                                                                + "/annonce"),
                                                A))
                                .andExpect(status().isOk()))
                        .get("annonceId")
                        .asLong();
        Annonce agencyAnnonce = annonces.findById(annonceId).orElseThrow();
        assertThat(agencyAnnonce.getOrgId()).isEqualTo(A);
        assertThat(agencyAnnonce.getPropertyId()).isEqualTo(propertyId);
        assertThat(agencyAnnonce.getMandateId()).isEqualTo(mandateId);
        assertThat(agencyAnnonce.getAddress()).isEqualTo("Malabata");

        // Annonce en ligne : le dossier passe « En commercialisation ».
        com.example.backend.util.TenantContext.setOrgId(A);
        events.publishEvent(new MandateAnnoncePublishedEvent(annonceId, mandateId, A));
        assertThat(dossiers.findById(dossierId).orElseThrow().getStatusCode())
                .isEqualTo("CRM_LISTED");
    }

    @Test
    void agencyNoLongerVerified_keepsItsMandates_butLeavesTheMarketplace() throws Exception {
        Long mandateId =
                accept(propose(openRequest(List.of("EXCLUSIVE")), A, "EXCLUSIVE"))
                        .get("id")
                        .asLong();
        OrganizationEntity org = organizations.findByOrgId(A).orElseThrow();
        org.setVerified(false);
        organizations.save(org);
        String mandate = "/api/v1/marketplace/mandates/" + mandateId;

        mockMvc.perform(agent(get("/api/v1/marketplace/mandates"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(mandateId));
        mockMvc.perform(agent(get(mandate), A)).andExpect(status().isOk());
        mockMvc.perform(agent(get(mandate + "/offers"), A)).andExpect(status().isOk());
        // Bourse et engagement d'un nouveau mandat : agence vérifiée seulement.
        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), A))
                .andExpect(status().isForbidden());
        mockMvc.perform(agent(post(mandate + "/signed"), A)).andExpect(status().isForbidden());
        // Une autre agence n'y gagne rien.
        mockMvc.perform(agent(get(mandate), B)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ PB-5

    @Test
    void pb5_exclusiveSuspendsOwnerListing_andRedirectsToTheAgency() throws Exception {
        Annonce ownerAnnonce = publishedAnnonce(OWNER, "OWNER", null);
        Long id = openRequest(List.of("EXCLUSIVE"));
        Long mandateId = accept(propose(id, A, "EXCLUSIVE")).get("id").asLong();

        assertThat(
                        AnnonceStatus.normalize(
                                annonces.findById(ownerAnnonce.getId()).orElseThrow().getStatus()))
                .isEqualTo(AnnonceStatus.SUSPENDED);
        json(
                        owner(post("/api/v1/owner/mandate-requests")),
                        Map.of("propertyId", propertyId, "mandateTypes", List.of("SIMPLE")))
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("EXCLUSIVE_MANDATE")));
        mockMvc.perform(owner(post("/api/v1/owner/properties/" + propertyId + "/annonce/publish")))
                .andExpect(status().isConflict());

        mockMvc.perform(agent(post("/api/v1/marketplace/mandates/" + mandateId + "/signed"), A))
                .andExpect(status().isOk());
        Annonce agencyAnnonce = publishedAnnonce(A, "AGENCY", mandateId);
        mockMvc.perform(get("/api/v1/portal/annonces/" + ownerAnnonce.getId()))
                .andExpect(status().isMovedPermanently())
                .andExpect(redirectedUrl("/api/v1/portal/annonces/" + agencyAnnonce.getId()));
    }

    // ------------------------------------------------------------------ PB-6

    @Test
    void pb6_simpleMandatesToTwoAgencies_showOnePropertyWithTwoPublishers() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        Long pa = propose(id, A, "SIMPLE");
        Long pb = propose(id, B, "SIMPLE");
        Long ma = accept(pa).get("id").asLong();
        // Mandat simple : une autre proposition simple reste acceptable.
        Long mb = accept(pb).get("id").asLong();

        Annonce aa = publishedAnnonce(A, "AGENCY", ma);
        Annonce ab = publishedAnnonce(B, "AGENCY", mb);

        JsonNode page =
                read(mockMvc.perform(get("/api/v1/portal/annonces").param("city", "Tanger")));
        long sameProperty = 0;
        for (JsonNode item : page.get("content")) {
            long itemId = item.get("id").asLong();
            if (itemId == aa.getId() || itemId == ab.getId()) {
                sameProperty++;
            }
        }
        assertThat(sameProperty).isEqualTo(1);
        mockMvc.perform(get("/api/v1/portal/annonces/" + aa.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishers.length()").value(2))
                .andExpect(jsonPath("$.publishers[0].name").value("Agence du Détroit"))
                .andExpect(jsonPath("$.publishers[1].name").value("Tanger Immo Conseil"));
    }

    // ------------------------------------------------------------------ PB-7

    @Test
    void pb7_directRequestForAPrivateProperty_onlyReachesTheChosenAgency() throws Exception {
        mockMvc.perform(owner(get("/api/v1/owner/agencies").param("city", "Tanger")))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Agence du Détroit"));
        Long id = directRequest(A);

        mockMvc.perform(agent(get("/api/v1/marketplace/direct-requests"), A))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].direct").value(true));
        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), B))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), B))
                .andExpect(status().isNotFound());
        json(
                        agent(post("/api/v1/marketplace/requests/" + id + "/proposals"), B),
                        Map.of("mandateType", "SIMPLE"))
                .andExpect(status().isNotFound());

        // Le bien n'a aucune annonce : la première fiche publique sera celle de l'agence.
        Long mandateId = accept(propose(id, A, "EXCLUSIVE")).get("id").asLong();
        assertThat(annonces.findByPropertyIdOrderByIdAsc(propertyId)).isEmpty();
        mockMvc.perform(agent(post("/api/v1/marketplace/mandates/" + mandateId + "/signed"), A));
        Annonce agencyAnnonce = publishedAnnonce(A, "AGENCY", mandateId);
        mockMvc.perform(get("/api/v1/portal/annonces/" + agencyAnnonce.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publisherKind").value("AGENCY"));
    }

    /** SF-26 : la demande d'un propriétaire suspendu quitte la bourse, et y revient ensuite. */
    @Test
    void suspendedOwnerLeavesTheMarketplace_andComesBack() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        suspendOwner(java.time.LocalDateTime.now());

        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), A))
                .andExpect(status().isNotFound());
        json(
                        agent(post("/api/v1/marketplace/requests/" + id + "/proposals"), A),
                        Map.of("mandateType", "SIMPLE"))
                .andExpect(status().isNotFound());

        suspendOwner(null);

        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), A))
                .andExpect(jsonPath("$[0].id").value(id));
    }

    @Test
    void directRequestOfASuspendedOwnerIsHiddenToo() throws Exception {
        directRequest(A);
        suspendOwner(java.time.LocalDateTime.now());

        mockMvc.perform(agent(get("/api/v1/marketplace/direct-requests"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private void suspendOwner(java.time.LocalDateTime since) {
        OrganizationEntity owner = organizations.findByOrgId(OWNER).orElseThrow();
        owner.setSuspendedAt(since);
        organizations.saveAndFlush(owner);
    }

    // ------------------------------------------------------------------ PB-8

    @Test
    void pb8_unansweredOrDeclinedDirectRequest_canBeOpenedToTheMarket() throws Exception {
        Long id = directRequest(A);
        mockMvc.perform(owner(post("/api/v1/owner/mandate-requests/" + id + "/open-to-market")))
                .andExpect(status().isConflict());

        // 72 h sans réponse.
        MandateRequestEntity r = requests.findById(id).orElseThrow();
        r.setOpenedAt(LocalDateTime.now().minusHours(73));
        requests.save(r);
        mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + id)))
                .andExpect(jsonPath("$.canOpenToMarket").value(true));
        r.setOpenedAt(LocalDateTime.now());
        requests.save(r);

        // Ou déclinée par l'agence.
        mockMvc.perform(agent(post("/api/v1/marketplace/requests/" + id + "/decline"), A))
                .andExpect(status().isOk());
        mockMvc.perform(owner(post("/api/v1/owner/mandate-requests/" + id + "/open-to-market")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visibility").value("MREQ_OPEN_MARKET"));

        mockMvc.perform(agent(get("/api/v1/marketplace/requests"), B))
                .andExpect(jsonPath("$[0].id").value(id));
        // L'agence d'abord choisie garde l'accès.
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), A))
                .andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ accès

    @Test
    void agentsOnlySeeTheirOwnProposals_andOwnerCannotUseTheMarketplace() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        Long proposal = propose(id, A, "SIMPLE");
        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/proposals/" + proposal),
                                A,
                                "agent-2",
                                "AGENT",
                                "PRO"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/proposals/" + proposal),
                                A,
                                "manager-1",
                                "MANAGER",
                                "PRO"))
                .andExpect(status().isOk());
        mockMvc.perform(owner(get("/api/v1/marketplace/requests")))
                .andExpect(status().isForbidden());
        mockMvc.perform(agent(get("/api/v1/owner/mandate-requests"), A))
                .andExpect(status().isForbidden());
    }

    // ------------------------------------------------- poste de travail de l'agence

    @Test
    void proposalCarriesTheProperty_andTheDateOfItsStatus() throws Exception {
        Long id = openRequest(List.of("EXCLUSIVE"));
        Long proposal = propose(id, A, "EXCLUSIVE");
        mockMvc.perform(owner(post("/api/v1/owner/proposals/" + proposal + "/shortlist")))
                .andExpect(status().isOk());

        mockMvc.perform(agent(get("/api/v1/marketplace/proposals"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].propertyType").value("Appartement"))
                .andExpect(jsonPath("$[0].surface").value(92.0))
                .andExpect(jsonPath("$[0].rooms").value(3))
                .andExpect(jsonPath("$[0].expectedPrice").value(1450000))
                .andExpect(jsonPath("$[0].status").value("MPROP_SHORTLISTED"))
                .andExpect(jsonPath("$[0].statusAt").exists())
                // Toujours rien qui identifie le propriétaire avant son choix.
                .andExpect(jsonPath("$[0].address").doesNotExist());
    }

    @Test
    void answerBefore_isTheResponseDelayForADirectRequest_theExpiryOtherwise() throws Exception {
        Long direct = directRequest(A);
        MandateRequestEntity r = requests.findById(direct).orElseThrow();
        JsonNode seen =
                read(mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + direct), A)));
        assertThat(LocalDateTime.parse(seen.get("answerBefore").asText()))
                .isCloseTo(
                        r.getOpenedAt().plusHours(72),
                        org.assertj.core.api.Assertions.within(
                                1, java.time.temporal.ChronoUnit.SECONDS));
        assertThat(seen.get("declined").asBoolean()).isFalse();

        mockMvc.perform(agent(post("/api/v1/marketplace/requests/" + direct + "/decline"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.declined").value(true))
                .andExpect(jsonPath("$.answerBefore").doesNotExist());
    }

    @Test
    void answerBefore_ofAnOpenRequest_isItsExpiry_thenNothingOnceClosed() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        JsonNode seen = read(mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), A)));
        assertThat(seen.get("answerBefore").asText()).isEqualTo(seen.get("expiresAt").asText());
        propose(id, A, "SIMPLE");
        mockMvc.perform(owner(post("/api/v1/owner/mandate-requests/" + id + "/cancel")))
                .andExpect(status().isOk());
        mockMvc.perform(agent(get("/api/v1/marketplace/requests/" + id), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answerBefore").doesNotExist());
    }

    @Test
    void mandateTellsWhereItsListingStands() throws Exception {
        JsonNode mandate = accept(propose(openRequest(List.of("SIMPLE")), A, "SIMPLE"));
        Long mandateId = mandate.get("id").asLong();
        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/mandates/" + mandateId),
                                A,
                                "manager-1",
                                "MANAGER",
                                "PRO"))
                .andExpect(jsonPath("$.annonceStatus").doesNotExist());
        publishedAnnonce(A, "AGENCY", mandateId);
        mockMvc.perform(
                        as(
                                get("/api/v1/marketplace/mandates/" + mandateId),
                                A,
                                "manager-1",
                                "MANAGER",
                                "PRO"))
                .andExpect(jsonPath("$.annonceStatus").value("PUBLISHED"));
    }

    // ------------------------------------------------- lot T4 : actions de fin de vie

    /** Un second propriétaire, pour vérifier qu'on n'agit jamais sur la demande d'un autre. */
    private <T extends MockHttpServletRequestBuilder> T otherOwner(T builder) {
        OrganizationEntity other =
                organizations
                        .findByOrgId("OWN-mkt0000002")
                        .orElseGet(
                                () -> {
                                    OrganizationEntity o = new OrganizationEntity();
                                    o.setOrgId("OWN-mkt0000002");
                                    o.setOrgType(OrganizationEntity.TYPE_OWNER);
                                    o.setDisplayName("Karim B.");
                                    o.setOwnerUserId("kc-owner-mkt-2");
                                    o.setOwnerPhone("+212661000444");
                                    return organizations.save(o);
                                });
        return as(builder, other.getOrgId(), "kc-owner-mkt-2", "OWNER");
    }

    private JsonNode ownerRequestView(Long requestId) throws Exception {
        return read(
                mockMvc.perform(owner(get("/api/v1/owner/mandate-requests/" + requestId)))
                        .andExpect(status().isOk()));
    }

    private String agencyProposalStatus(Long proposalId, String org) throws Exception {
        return read(mockMvc.perform(
                                as(
                                        get("/api/v1/marketplace/proposals/" + proposalId),
                                        org,
                                        "manager-" + org,
                                        "MANAGER",
                                        "PRO"))
                        .andExpect(status().isOk()))
                .get("status")
                .asText();
    }

    @Test
    void ownerCancelsARequest_openProposalsAreDeclined_onlyOnce_andOnlyByThatOwner()
            throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        Long proposal = propose(id, A, "SIMPLE");
        String url = "/api/v1/owner/mandate-requests/" + id + "/cancel";

        // Autre propriétaire : la demande n'existe pas pour lui. Agence : route du propriétaire.
        mockMvc.perform(otherOwner(post(url))).andExpect(status().isNotFound());
        mockMvc.perform(agent(post(url), A)).andExpect(status().isForbidden());
        assertThat(ownerRequestView(id).get("status").asText()).isEqualTo("MREQ_OPEN");

        mockMvc.perform(owner(post(url)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MREQ_CANCELLED"));
        assertThat(ownerRequestView(id).get("status").asText()).isEqualTo("MREQ_CANCELLED");
        assertThat(agencyProposalStatus(proposal, A)).isEqualTo("MPROP_DECLINED");

        // Rejouée : refusée, rien ne change.
        mockMvc.perform(owner(post(url))).andExpect(status().isConflict());
        assertThat(ownerRequestView(id).get("status").asText()).isEqualTo("MREQ_CANCELLED");
        // Plus de proposition possible sur une demande annulée.
        json(
                        agent(post("/api/v1/marketplace/requests/" + id + "/proposals"), B),
                        Map.of("mandateType", "SIMPLE", "durationMonths", 3))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void ownerShortlistsAPendingProposal_once_andOnlyTheirOwn() throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        Long proposal = propose(id, A, "SIMPLE");
        String url = "/api/v1/owner/proposals/" + proposal + "/shortlist";

        mockMvc.perform(otherOwner(post(url))).andExpect(status().isNotFound());
        mockMvc.perform(agent(post(url), A)).andExpect(status().isForbidden());
        assertThat(agencyProposalStatus(proposal, A)).isEqualTo("MPROP_SENT");

        mockMvc.perform(owner(post(url))).andExpect(status().isOk());
        assertThat(ownerRequestView(id).get("proposals").get(0).get("status").asText())
                .isEqualTo("MPROP_SHORTLISTED");
        assertThat(agencyProposalStatus(proposal, A)).isEqualTo("MPROP_SHORTLISTED");

        // Rejouée : la proposition n'est plus « envoyée ».
        mockMvc.perform(owner(post(url))).andExpect(status().isConflict());
        // Une proposition retenue peut toujours être acceptée.
        JsonNode mandate = accept(proposal);
        assertThat(mandate.get("status").asText()).isEqualTo("MANDATE_PENDING_SIGNATURE");
        assertThat(mandate.get("mandateType").asText()).isEqualTo("SIMPLE");
    }

    @Test
    void agencyWithdrawsItsProposal_authorOrManager_notAColleague_notAnotherAgency()
            throws Exception {
        Long id = openRequest(List.of("SIMPLE"));
        Long proposal = propose(id, A, "SIMPLE");
        String url = "/api/v1/marketplace/proposals/" + proposal + "/withdraw";

        // Un collègue agent (pas l'auteur) et une autre agence : introuvable. Le propriétaire :
        // refusé.
        mockMvc.perform(as(post(url), A, "agent-2", "AGENT", "PRO"))
                .andExpect(status().isNotFound());
        mockMvc.perform(agent(post(url), B)).andExpect(status().isNotFound());
        mockMvc.perform(owner(post(url))).andExpect(status().isForbidden());
        assertThat(agencyProposalStatus(proposal, A)).isEqualTo("MPROP_SENT");

        // Agence en lecture seule ou module coupé : refusé avant toute écriture.
        agencyStates.readOnly(A);
        mockMvc.perform(agent(post(url), A))
                .andExpect(status().isPaymentRequired())
                .andExpect(
                        jsonPath("$.detail")
                                .value(
                                        org.hamcrest.Matchers.containsString(
                                                "SUBSCRIPTION_READ_ONLY")));
        agencyStates.active(A);
        agencyStates.moduleOff(A, Feature.MODULE_MANDATE_MARKETPLACE);
        mockMvc.perform(agent(post(url), A))
                .andExpect(status().isForbidden())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("FEATURE_DISABLED")));
        agencyStates.moduleOn(A, Feature.MODULE_MANDATE_MARKETPLACE);
        assertThat(agencyProposalStatus(proposal, A)).isEqualTo("MPROP_SENT");

        // L'auteur retire ; le propriétaire ne la voit plus en attente.
        mockMvc.perform(agent(post(url), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MPROP_WITHDRAWN"));
        assertThat(ownerRequestView(id).toString()).doesNotContain("MPROP_SENT");
        // Rejouée : refusée ; le propriétaire ne peut plus l'accepter.
        mockMvc.perform(agent(post(url), A)).andExpect(status().isConflict());
        mockMvc.perform(owner(post("/api/v1/owner/proposals/" + proposal + "/accept/start")))
                .andExpect(status().is4xxClientError());
        // Le manager de l'agence peut retirer la proposition d'un de ses agents.
        propertyId = createProperty(); // une seule demande ouverte par bien
        Long second = propose(openRequest(List.of("SIMPLE")), A, "SIMPLE");
        mockMvc.perform(
                        as(
                                post("/api/v1/marketplace/proposals/" + second + "/withdraw"),
                                A,
                                "manager-1",
                                "MANAGER",
                                "PRO"))
                .andExpect(status().isOk());
    }

    @Test
    void performanceIndexIsShownToOwnersOnlyOncePublished_byAdminOrManager() throws Exception {
        String url = "/api/v1/agency/marketplace-profile/performance/publication";
        String shown = "/api/v1/owner/agencies/performance?orgIds=" + A;
        // Indice fiable = au moins 3 mesures (ici : délai de proposition sur 3 demandes).
        for (int i = 0; i < 3; i++) {
            propertyId = createProperty();
            propose(openRequest(List.of("SIMPLE")), A, "SIMPLE");
        }

        mockMvc.perform(owner(get(shown)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        // Un agent ne publie pas l'indice de l'agence ; le propriétaire non plus.
        json(agent(put(url), A), Map.of("published", true)).andExpect(status().isForbidden());
        json(owner(put(url)), Map.of("published", true)).andExpect(status().isForbidden());
        agencyStates.readOnly(A);
        json(as(put(url), A, "admin-" + A, "ADMIN"), Map.of("published", true))
                .andExpect(status().isPaymentRequired());
        agencyStates.active(A);
        mockMvc.perform(owner(get(shown))).andExpect(jsonPath("$.length()").value(0));

        json(as(put(url), A, "manager-1", "MANAGER", "PRO"), Map.of("published", true))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(true));
        mockMvc.perform(owner(get(shown)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].agencyOrgId").value(A));
        // Une agence ne publie que son propre indice : B publiée n'affiche pas A, et inversement.
        mockMvc.perform(owner(get("/api/v1/owner/agencies/performance?orgIds=" + B)))
                .andExpect(jsonPath("$.length()").value(0));

        // Retirer : l'indice disparaît pour les propriétaires ; rejouer ne change rien.
        json(as(put(url), A, "admin-" + A, "ADMIN"), Map.of("published", false))
                .andExpect(status().isOk());
        json(as(put(url), A, "admin-" + A, "ADMIN"), Map.of("published", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.published").value(false));
        mockMvc.perform(owner(get(shown))).andExpect(jsonPath("$.length()").value(0));
    }
}
