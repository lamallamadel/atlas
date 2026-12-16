package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.PropertyEntity;
import com.example.backend.entity.RealEstateProgram;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.entity.enums.OutboundMessageStatus;
import com.example.backend.entity.enums.ProgramStatus;
import com.example.backend.mandate.AgencyDirectoryService;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.PropertyRepository;
import com.example.backend.repository.RealEstateProgramRepository;
import com.example.backend.service.OutboundJobWorker;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * SF-26, EX-PLT-006 : une organisation suspendue quitte le portail et les envois sans que ses
 * annonces changent de statut ; l'agence voisine ne voit aucune différence.
 */
@BackendE2ETest
class SuspendedVisibilityBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "vis-plateforme";
    private static final String A = "vis-agence-a";
    private static final String B = "vis-agence-b";
    private static final byte[] JPEG = {
        (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10
    };

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private OrganizationRepository organizations;
    @Autowired private AnnonceRepository annonces;
    @Autowired private PropertyRepository properties;
    @Autowired private RealEstateProgramRepository programs;
    @Autowired private OutboundMessageRepository messages;
    @Autowired private OutboundJobWorker worker;
    @Autowired private AgencyDirectoryService directory;

    private Annonce listingA;
    private Annonce listingB;

    @BeforeEach
    void twoAgencies() {
        agency(A, "Agence A");
        agency(B, "Agence B");
        listingA = listing(A, "Appartement de A");
        listingB = listing(B, "Appartement de B");
    }

    private void agency(String orgId, String name) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(name);
        o.setVerified(true);
        organizations.saveAndFlush(o);
    }

    private Annonce listing(String orgId, String title) {
        return data.annonceBuilder()
                .withOrgId(orgId)
                .withTitle(title)
                .withCity("Tanger")
                .withStatus(AnnonceStatus.PUBLISHED)
                .withPhotos()
                .persist();
    }

    private RealEstateProgram program(String orgId) {
        RealEstateProgram p = new RealEstateProgram();
        p.setOrgId(orgId);
        p.setName("Résidence " + orgId);
        p.setCity("Tanger");
        p.setStatus(ProgramStatus.ACTIVE);
        return programs.saveAndFlush(p);
    }

    private void suspendA() throws Exception {
        decide(post("/api/v1/admin/organizations/" + A + "/suspend"));
    }

    private void reactivateA() throws Exception {
        decide(post("/api/v1/admin/organizations/" + A + "/reactivate"));
    }

    private void decide(MockHttpServletRequestBuilder decision) throws Exception {
        mockMvc.perform(
                        decision.header(TENANT_HEADER, PLATFORM)
                                .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"Contrôle\"}"))
                .andExpect(status().isOk());
    }

    private void expectCode(Map<String, Integer> codes) throws Exception {
        Map<String, Integer> actual = new LinkedHashMap<>();
        for (String path : codes.keySet()) {
            actual.put(path, mockMvc.perform(get(path)).andReturn().getResponse().getStatus());
        }
        assertThat(actual).isEqualTo(codes);
    }

    private Long uploadPhoto() throws Exception {
        var upload =
                multipart("/api/v1/annonces/" + listingA.getId() + "/media")
                        .file(new MockMultipartFile("files", "salon.jpg", "image/jpeg", JPEG));
        upload.header(TENANT_HEADER, A).with(asUser(A, "agent-a", "ADMIN"));
        String body =
                mockMvc.perform(upload)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get(0).get("id").asLong();
    }

    private String feedToken() throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/integrations/mubawab/feed")
                                        .header(TENANT_HEADER, A)
                                        .with(asUser(A, "admin-a", "ADMIN")))
                        .andExpect(status().is2xxSuccessful())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return body.replaceAll("(?s).*?/feeds/([A-Za-z0-9_-]{43})\\.xml.*", "$1");
    }

    @Test
    void portalIsFullWhenNobodyIsSuspended() throws Exception {
        mockMvc.perform(get("/api/v1/portal/annonces?size=100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", hasItem("Appartement de A")))
                .andExpect(jsonPath("$.content[*].title", hasItem("Appartement de B")));
    }

    @Test
    void suspendedAgencyLeavesThePortalAndComesBack() throws Exception {
        Long photo = uploadPhoto();
        Long programA = program(A).getId();
        Long programB = program(B).getId();
        String key = organizations.findByOrgId(A).orElseThrow().getPublicKey();
        String feed = feedToken();

        Map<String, Integer> visible = new LinkedHashMap<>();
        visible.put("/api/v1/portal/annonces/" + listingA.getId(), 200);
        visible.put("/api/v1/portal/annonces/" + listingA.getId() + "/media/" + photo, 200);
        visible.put("/api/v1/portal/programmes/" + programA, 200);
        visible.put("/api/v1/portal/agences/agence-a-" + key, 200);
        visible.put("/api/v1/portal/feeds/" + feed + ".xml", 200);
        expectCode(visible);

        suspendA();

        Map<String, Integer> hidden = new LinkedHashMap<>(visible);
        hidden.replaceAll((path, code) -> 404);
        hidden.put("/api/v1/portal/annonces/" + listingB.getId(), 200);
        hidden.put("/api/v1/portal/programmes/" + programB, 200);
        expectCode(hidden);
        mockMvc.perform(get("/api/v1/portal/annonces?size=100"))
                .andExpect(jsonPath("$.content[*].title", not(hasItem("Appartement de A"))))
                .andExpect(jsonPath("$.content[*].title", hasItem("Appartement de B")));
        mockMvc.perform(get("/api/v1/portal/programmes"))
                .andExpect(jsonPath("$[*].name", not(hasItem("Résidence " + A))))
                .andExpect(jsonPath("$[*].name", hasItem("Résidence " + B)));
        assertThat(annonces.findById(listingA.getId()).orElseThrow().getStatus())
                .isEqualTo(AnnonceStatus.PUBLISHED);

        reactivateA();

        expectCode(visible);
    }

    @Test
    void noContactReachesASuspendedAgency() throws Exception {
        suspendA();

        mockMvc.perform(
                        post("/api/v1/portal/leads")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"annonceId\":"
                                                + listingA.getId()
                                                + ",\"name\":\"Salma\",\"phone\":\"+212612345678\","
                                                + "\"consent\":true}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theListingOfAnotherAgencyForTheSamePropertyStaysVisible() throws Exception {
        // Le portail ne montre qu'une carte par bien, la plus ancienne : celle de A, suspendue, ne
        // doit pas emporter celle de B.
        PropertyEntity property = new PropertyEntity();
        property.setOrgId(B);
        property.setTitle("Appartement");
        property.setTransactionType("SALE");
        property.setCity("Tanger");
        property = properties.saveAndFlush(property);
        listingA.setPropertyId(property.getId());
        listingB.setPropertyId(property.getId());
        annonces.saveAndFlush(listingA);
        annonces.saveAndFlush(listingB);

        suspendA();

        mockMvc.perform(get("/api/v1/portal/annonces?size=100"))
                .andExpect(jsonPath("$.content[*].title", hasItem("Appartement de B")));
    }

    @Test
    void suspendedAgencyLeavesTheMandateMarketplace() throws Exception {
        assertThat(directory.isVerified(A)).isTrue();

        suspendA();

        assertThat(directory.isVerified(A)).isFalse();
        assertThat(organizations.findByOrgId(A).orElseThrow().isVerified()).isTrue();
    }

    @Test
    void queuedMessageFailsWithoutRetry() throws Exception {
        OutboundMessageEntity m = new OutboundMessageEntity();
        m.setOrgId(A);
        m.setChannel(MessageChannel.EMAIL);
        m.setDirection("OUTBOUND");
        m.setTo("client@exemple.ma");
        m.setPayloadJson(Map.of("body", "Bonjour"));
        m.setStatus(OutboundMessageStatus.QUEUED);
        m.setIdempotencyKey(UUID.randomUUID().toString());
        m.setAttemptCount(0);
        m.setMaxAttempts(5);
        m = messages.saveAndFlush(m);
        suspendA();

        worker.processMessage(m);

        OutboundMessageEntity after = messages.findById(m.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(OutboundMessageStatus.FAILED);
        assertThat(after.getErrorCode()).isEqualTo("ORG_SUSPENDED");
        assertThat(after.getProviderMessageId()).isNull();
    }
}
