package com.example.backend.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.brain.BrainVisionClient;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.platform.PlatformJournal;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.PhoneVerificationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

/**
 * Cas d'usage n°1, lot A : inscription par code (PA-1), publication par un particulier avec
 * modération a priori (PA-2), lead routé vers le propriétaire et lui seul (PA-3), cloisonnement des
 * routes propriétaire et Pro (PA-4).
 */
@BackendE2ETest
@org.springframework.test.context.event.RecordApplicationEvents
class OwnerSpaceBackendE2ETest extends BaseBackendE2ETest {

    private static final String AGENCY = "agence-tanger";
    private static final byte[] JPEG = {
        (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3
    };

    @Autowired private PlatformJournal journal;
    @Autowired private org.springframework.test.context.event.ApplicationEvents events;
    @Autowired private OrganizationRepository organizations;
    @Autowired private PhoneVerificationRepository verifications;
    @Autowired private AnnonceRepository annonces;
    @Autowired private DossierRepository dossiers;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    @MockitoBean private OtpSender otpSender;
    @MockitoBean private OwnerDirectory ownerDirectory;
    @MockitoBean private BrainVisionClient visionClient;

    private final List<String> sentCodes = new ArrayList<>();

    @BeforeEach
    void setUp() {
        sentCodes.clear();
        when(otpSender.send(any(), any()))
                .thenAnswer(
                        inv -> {
                            sentCodes.add(inv.getArgument(1));
                            return "SMS";
                        });
        when(ownerDirectory.createOwner(any())).thenReturn("kc-owner-1");
    }

    @AfterEach
    void tearDown() {
        // @BackendE2ETest est transactionnel : les données sont annulées après chaque test.
        com.example.backend.util.TenantContext.clear();
    }

    // ---------- helpers ----------

    private ResultActions postJson(String url, Object body) throws Exception {
        return mockMvc.perform(
                post(url)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private <T extends MockHttpServletRequestBuilder> T as(T builder, String org, String... roles) {
        builder.header(TENANT_HEADER, org).header(CORRELATION_ID_HEADER, "owner-test");
        builder.with(jwtWithRoles(org, roles));
        return builder;
    }

    private String signup(String phone) throws Exception {
        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", phone))
                .andExpect(status().isAccepted());
        String code = sentCodes.get(sentCodes.size() - 1);
        postJson(
                        "/api/v1/portal/owner/signup/complete",
                        Map.of(
                                "phone",
                                phone,
                                "code",
                                code,
                                "firstName",
                                "Nadia",
                                "lastName",
                                "Idrissi",
                                "password",
                                "motdepasse-solide",
                                "acceptTerms",
                                true))
                .andExpect(status().isCreated());
        String e164 = PhoneNumbers.normalize(phone).orElseThrow();
        return organizations.findAll().stream()
                .filter(o -> e164.equals(o.getOwnerPhone()))
                .findFirst()
                .orElseThrow()
                .getOrgId();
    }

    private Long createProperty(String org, String title) throws Exception {
        MvcResult res =
                mockMvc.perform(
                                as(post("/api/v1/owner/properties"), org, "OWNER")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        Map.of(
                                                                "title", title,
                                                                "transactionType", "SALE",
                                                                "propertyType", "Appartement",
                                                                "city", "Tanger",
                                                                "district", "Malabata",
                                                                "address",
                                                                        "12 rue des Oliviers, 3e étage",
                                                                "surface", 92.0,
                                                                "rooms", 3,
                                                                "expectedPrice", 1450000))))
                        .andExpect(status().isCreated())
                        .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asLong();
    }

    private JsonNode writeListing(String org, Long propertyId) throws Exception {
        MvcResult res =
                mockMvc.perform(
                                as(
                                                put(
                                                        "/api/v1/owner/properties/"
                                                                + propertyId
                                                                + "/annonce"),
                                                org,
                                                "OWNER")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        Map.of(
                                                                "title",
                                                                "Appartement lumineux vue mer à Malabata",
                                                                "description",
                                                                "Trois pièces de 92 m² au troisième étage, vue sur la baie,"
                                                                        + " cuisine équipée, parking en sous-sol, proche des écoles.",
                                                                "price",
                                                                1450000))))
                        .andExpect(status().isOk())
                        .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private void addPhotos(String org, Long propertyId, int count) throws Exception {
        var builder = multipart("/api/v1/owner/properties/" + propertyId + "/annonce/photos");
        for (int i = 0; i < count; i++) {
            builder.file(new MockMultipartFile("files", "photo" + i + ".jpg", "image/jpeg", JPEG));
        }
        builder.header(TENANT_HEADER, org).header(CORRELATION_ID_HEADER, "owner-test");
        builder.with(jwtWithRoles(org, "OWNER"));
        mockMvc.perform(builder).andExpect(status().isOk());
    }

    private JsonNode publish(String org, Long propertyId) throws Exception {
        MvcResult res =
                mockMvc.perform(
                                as(
                                        post(
                                                "/api/v1/owner/properties/"
                                                        + propertyId
                                                        + "/annonce/publish"),
                                        org,
                                        "OWNER"))
                        .andExpect(status().isOk())
                        .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString());
    }

    private Long readyListing(String org, String title) throws Exception {
        Long propertyId = createProperty(org, title);
        writeListing(org, propertyId);
        addPhotos(org, propertyId, 3);
        return propertyId;
    }

    // ---------- PA-1 ----------

    @Test
    void ownerSignsUpWithAPhoneCode_onceperNumber() throws Exception {
        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", "06 61 22 33 44"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.channel").value("SMS"));
        assertThat(sentCodes).hasSize(1);

        Map<String, Object> wrong =
                Map.of(
                        "phone", "0661223344",
                        "code", "000000".equals(sentCodes.get(0)) ? "111111" : "000000",
                        "firstName", "Nadia",
                        "lastName", "Idrissi",
                        "password", "motdepasse-solide",
                        "acceptTerms", true);
        postJson("/api/v1/portal/owner/signup/complete", wrong).andExpect(status().isBadRequest());

        Map<String, Object> ok = new java.util.HashMap<>(wrong);
        ok.put("code", sentCodes.get(0));
        postJson("/api/v1/portal/owner/signup/complete", ok)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("212661223344"))
                .andExpect(jsonPath("$.orgId").doesNotExist());

        OrganizationEntity org =
                organizations.findAll().stream()
                        .filter(OrganizationEntity::isOwner)
                        .findFirst()
                        .orElseThrow();
        assertThat(org.getOwnerPhone()).isEqualTo("+212661223344");
        assertThat(org.getOrgId()).startsWith("OWN-");
        assertThat(org.getTermsAcceptedAt()).isNotNull();
        // Le code n'est pas stocké en clair.
        assertThat(verifications.findAll())
                .allSatisfy(v -> assertThat(v.getCodeHash()).doesNotContain(sentCodes.get(0)));

        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", "+212661223344"))
                .andExpect(status().isConflict());
    }

    @Test
    void signupRequiresTermsAndAValidPhone() throws Exception {
        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", "12"))
                .andExpect(status().isBadRequest());
        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", "0612345678"))
                .andExpect(status().isAccepted());
        postJson(
                        "/api/v1/portal/owner/signup/complete",
                        Map.of(
                                "phone", "0612345678",
                                "code", sentCodes.get(0),
                                "firstName", "A",
                                "lastName", "B",
                                "password", "motdepasse-solide",
                                "acceptTerms", false))
                .andExpect(status().isBadRequest());
    }

    // ---------- Mot de passe oublié par SMS (PLAN_AUTH_ONBOARDING, phase 2) ----------

    private static final String RESET = "/api/v1/portal/owner/password-reset";

    @Test
    void anOwnerResetsTheirPasswordWithASmsCode_andAllSessionsAreClosed() throws Exception {
        signup("0661223344");
        sentCodes.clear();

        postJson(RESET + "/start", Map.of("phone", "06 61 22 33 44"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("CODE_SENT_IF_ACCOUNT"));
        assertThat(sentCodes).hasSize(1);

        // Règle locale non suivie : refusé avant le code, qui reste utilisable.
        postJson(
                        RESET + "/complete",
                        Map.of("phone", "0661223344", "code", sentCodes.get(0), "password", "court"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("10")));
        postJson(
                        RESET + "/complete",
                        Map.of(
                                "phone", "0661223344",
                                "code", sentCodes.get(0),
                                "password", "212661223344"))
                .andExpect(status().isBadRequest());
        verify(ownerDirectory, never()).resetPassword(any(), any());

        postJson(
                        RESET + "/complete",
                        Map.of(
                                "phone", "0661223344",
                                "code", sentCodes.get(0),
                                "password", "nouveau-mot-de-passe"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PASSWORD_CHANGED"));
        verify(ownerDirectory).resetPassword("kc-owner-1", "nouveau-mot-de-passe");

        // Le code ne sert qu'une fois.
        postJson(
                        RESET + "/complete",
                        Map.of(
                                "phone", "0661223344",
                                "code", sentCodes.get(0),
                                "password", "encore-un-autre-mdp"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anUnknownNumberGetsTheSameAnswerButNoCode() throws Exception {
        postJson(RESET + "/start", Map.of("phone", "0699887766"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("CODE_SENT_IF_ACCOUNT"));
        assertThat(sentCodes).isEmpty();

        postJson(
                        RESET + "/complete",
                        Map.of("phone", "0699887766", "code", "123456", "password", "nouveau-mdp-123"))
                .andExpect(status().isBadRequest());
        postJson(RESET + "/start", Map.of("phone", "12")).andExpect(status().isBadRequest());
        verify(ownerDirectory, never()).resetPassword(any(), any());
    }

    /** Mêmes limites pour un numéro inscrit ou non : le 429 ne révèle pas les comptes. */
    @Test
    void aRegisteredAndAnUnknownNumberHitTheSameLimit() throws Exception {
        signup("0661223344");
        for (String phone : List.of("0661223344", "0699887766")) {
            for (int i = 0; i < 3; i++) {
                postJson(RESET + "/start", Map.of("phone", phone)).andExpect(status().isAccepted());
            }
            postJson(RESET + "/start", Map.of("phone", phone))
                    .andExpect(status().isTooManyRequests());
        }
    }

    @Test
    void aFailedSmsAnswersLikeASentOne() throws Exception {
        signup("0661223344");
        org.mockito.Mockito.when(otpSender.send(any(), any()))
                .thenThrow(new IllegalStateException("fournisseur SMS indisponible"));

        postJson(RESET + "/start", Map.of("phone", "0661223344"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("CODE_SENT_IF_ACCOUNT"));
    }

    @Test
    void aPasswordRefusedByTheDirectoryIsReportedAsSuch() throws Exception {
        signup("0661223344");
        sentCodes.clear();
        org.mockito.Mockito.doThrow(OwnerPasswords.rejected())
                .when(ownerDirectory)
                .resetPassword(any(), any());

        postJson(RESET + "/start", Map.of("phone", "0661223344")).andExpect(status().isAccepted());
        postJson(
                        RESET + "/complete",
                        Map.of(
                                "phone", "0661223344",
                                "code", sentCodes.get(0),
                                "password", "un-ancien-mot-de-passe"))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("PASSWORD_REJECTED")));
    }

    @Test
    void signupAppliesTheSamePasswordRulesAsTheDirectory() throws Exception {
        postJson("/api/v1/portal/owner/signup/start", Map.of("phone", "0612345678"))
                .andExpect(status().isAccepted());
        postJson(
                        "/api/v1/portal/owner/signup/complete",
                        Map.of(
                                "phone", "0612345678",
                                "code", sentCodes.get(0),
                                "firstName", "Nadia",
                                "lastName", "Idrissi",
                                "password", "neufcarac",
                                "acceptTerms", true))
                .andExpect(status().isBadRequest());
        verify(ownerDirectory, never()).createOwner(any());
    }

    // ---------- PA-2 ----------

    @Test
    void firstListingWaitsForModerationThenAppearsAsPrivateSeller() throws Exception {
        String org = signup("0661223344");
        Long propertyId = readyListing(org, "Appartement Malabata");

        JsonNode pending = publish(org, propertyId);
        assertThat(pending.get("status").asText()).isEqualTo("DRAFT");
        assertThat(pending.get("moderationStatus").asText()).isEqualTo("MOD_PENDING");
        Long annonceId = pending.get("id").asLong();
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                .andExpect(status().isNotFound());

        // La plateforme voit l'annonce en attente, toutes organisations confondues.
        mockMvc.perform(
                        as(
                                get("/api/v1/admin/moderation/owner-annonces"),
                                "ORG-001",
                                "SUPER_ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(annonceId))
                .andExpect(jsonPath("$[0].photoCount").value(3));
        // Une agence n'y a pas accès.
        mockMvc.perform(as(get("/api/v1/admin/moderation/owner-annonces"), AGENCY, "ADMIN"))
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/admin/moderation/owner-annonces/"
                                                + annonceId
                                                + "/approve"),
                                "ORG-001",
                                "SUPER_ADMIN"))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publisherKind").value("OWNER"))
                .andExpect(jsonPath("$.address").value("Malabata"))
                .andExpect(jsonPath("$.photos.length()").value(3));
        String body =
                mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body)
                .doesNotContain("rue des Oliviers")
                .doesNotContain(org)
                .doesNotContain("+212661223344");
        String photoUrl = objectMapper.readTree(body).get("photos").get(0).asText();
        mockMvc.perform(get(photoUrl)).andExpect(status().isOk());

        // Propriétaire de confiance : la deuxième annonce part sans modération.
        Long second = readyListing(org, "Studio centre-ville");
        JsonNode published = publish(org, second);
        assertThat(published.get("status").asText()).isEqualTo("PUBLISHED");
    }

    private void moderate(Long annonceId, String path) throws Exception {
        mockMvc.perform(
                        as(post("/api/v1/admin/" + path), "ORG-001", "SUPER_ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reason\":\"Photos d'un autre bien\"}"))
                .andExpect(status().is2xxSuccessful());
    }

    /** SF-26, R-PLT-26 : la confiance déjà acquise ne suffit plus après une suspension. */
    @Test
    void aListingSuspendedByAtlasComesBackOnlyThroughModeration() throws Exception {
        String org = signup("0661223344");
        Long first = publish(org, readyListing(org, "Villa Achakar")).get("id").asLong();
        moderate(first, "moderation/owner-annonces/" + first + "/approve");
        Long property = readyListing(org, "Studio centre-ville");
        Long annonceId = publish(org, property).get("id").asLong();
        mockMvc.perform(
                        post("/api/v1/portal/annonces/" + annonceId + "/reports")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"reasonCode\":\"REPORT_FRAUD\"}"))
                .andExpect(status().isCreated());
        moderate(annonceId, "reported-listings/" + annonceId + "/suspend");
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                .andExpect(status().isNotFound());

        JsonNode again = publish(org, property);
        assertThat(again.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(again.get("moderationStatus").asText()).isEqualTo("MOD_PENDING");

        moderate(annonceId, "moderation/owner-annonces/" + annonceId + "/approve");
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId)).andExpect(status().isOk());
        assertThat(annonces.findById(annonceId).orElseThrow().getPlatformHeldAt()).isNull();
    }

    @Test
    void incompleteListingCannotBeSubmitted_andRejectionNeedsANote() throws Exception {
        String org = signup("0661223344");
        Long propertyId = createProperty(org, "Villa Achakar");
        writeListing(org, propertyId);
        addPhotos(org, propertyId, 1);
        mockMvc.perform(
                        as(
                                post("/api/v1/owner/properties/" + propertyId + "/annonce/publish"),
                                org,
                                "OWNER"))
                .andExpect(status().isBadRequest());

        addPhotos(org, propertyId, 2);
        Long annonceId = publish(org, propertyId).get("id").asLong();
        mockMvc.perform(
                        as(
                                        post(
                                                "/api/v1/admin/moderation/owner-annonces/"
                                                        + annonceId
                                                        + "/reject"),
                                        "ORG-001",
                                        "SUPER_ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        as(
                                        post(
                                                "/api/v1/admin/moderation/owner-annonces/"
                                                        + annonceId
                                                        + "/reject"),
                                        "ORG-001",
                                        "SUPER_ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"note\":\"Photos floues\"}"))
                .andExpect(status().isNoContent());
        Annonce a = annonces.findById(annonceId).orElseThrow();
        assertThat(a.getModerationStatus()).isEqualTo("MOD_REJECTED");
        assertThat(AnnonceStatus.normalize(a.getStatus())).isEqualTo(AnnonceStatus.DRAFT);
        assertThat(ownerAlerts())
                .singleElement()
                .satisfies(x -> assertThat(x.text()).contains("Photos floues"));
        // Le filtre du journal par organisation doit retrouver la décision.
        assertThat(journal.search(org, "LISTING_REJECTED", PageRequest.of(0, 5)).getContent())
                .hasSize(1);
    }

    @Test
    void aSuspiciousListingGoesToModeration_whoseApprovalPublishesIt_andTheOwnerIsTold()
            throws Exception {
        String org = signup("0661223344");
        // Propriétaire de confiance : sans signal, l'annonce partirait sans modération.
        Long first = publish(org, readyListing(org, "Appartement A")).get("id").asLong();
        moderate(first, "moderation/owner-annonces/" + first + "/approve");

        Long propertyId = readyListing(org, "Appartement B");
        Annonce flagged = annonces.findFirstByOrgIdAndPropertyId(org, propertyId).orElseThrow();
        flagged.setFraudScore(60);
        flagged.setFraudStatut("FRAUDULEUX");
        flagged.setDuplicateOfId(first);
        flagged.setDuplicateStatut("DOUBLON_CERTAIN");
        annonces.saveAndFlush(flagged);

        JsonNode pending = publish(org, propertyId);
        assertThat(pending.get("moderationStatus").asText()).isEqualTo("MOD_PENDING");
        Long id = pending.get("id").asLong();
        moderate(id, "moderation/owner-annonces/" + id + "/approve");
        assertThat(
                        AnnonceStatus.normalize(annonces.findById(id).orElseThrow().getStatus()))
                .isEqualTo(AnnonceStatus.PUBLISHED);
        assertThat(ownerAlerts()).anyMatch(a -> a.text().contains("est en ligne"));
        assertThat(ownerAlerts().get(0).linkParam()).startsWith("b");
    }

    private List<PlatformAlert> ownerAlerts() {
        return events.stream(PlatformAlert.class)
                .filter(a -> a.audience() == PlatformAlert.Audience.OWNER)
                .toList();
    }

    // ---------- PA-3 ----------

    @Test
    void leadOnAnOwnerListingReachesThatOwnerOnly() throws Exception {
        String org = signup("0661223344");
        testDataBuilder
                .annonceBuilder()
                .withOrgId(AGENCY)
                .withType(AnnonceType.SALE)
                .withStatus(AnnonceStatus.PUBLISHED)
                .withCity("Tanger")
                .persist();
        Long propertyId = readyListing(org, "Appartement Malabata");
        Long annonceId = publish(org, propertyId).get("id").asLong();
        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/admin/moderation/owner-annonces/"
                                                + annonceId
                                                + "/approve"),
                                "ORG-001",
                                "SUPER_ADMIN"))
                .andExpect(status().isNoContent());

        PortalLeadRequest lead = new PortalLeadRequest();
        lead.setAnnonceId(annonceId);
        lead.setRequestType("VISIT");
        lead.setName("Yasmine B.");
        lead.setPhone("+212611223344");
        lead.setMessage("Disponible samedi.");
        lead.setConsent(true);
        postJson("/api/v1/portal/leads", lead).andExpect(status().isCreated());

        List<Dossier> created =
                dossiers.findAll().stream()
                        .filter(d -> "+212611223344".equals(d.getLeadPhone()))
                        .toList();
        assertThat(created).hasSize(1);
        assertThat(created.get(0).getOrgId()).isEqualTo(org);

        MvcResult res =
                mockMvc.perform(as(get("/api/v1/owner/leads"), org, "OWNER"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[0].name").value("Yasmine B."))
                        .andExpect(jsonPath("$[0].statusLabel").value("Nouveau"))
                        .andReturn();
        Long leadId =
                objectMapper
                        .readTree(res.getResponse().getContentAsString())
                        .get(0)
                        .get("id")
                        .asLong();

        mockMvc.perform(
                        as(put("/api/v1/owner/leads/" + leadId + "/status"), org, "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"statusCode\":\"CRM_QUALIFYING\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statusLabel").value("En contact"));

        // L'agence ne voit pas ce lead.
        mockMvc.perform(as(get("/api/v1/dossiers/" + leadId), AGENCY, "PRO"))
                .andExpect(status().isNotFound());
    }

    // ---------- PA-4 ----------

    private ResultActions putProperty(String org, Long id, Map<String, Object> changes)
            throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("title", "Bien corrigé");
        body.put("transactionType", "SALE");
        body.put("propertyType", "Appartement");
        body.put("city", "Tanger");
        body.put("district", "Malabata");
        body.put("surface", 92.0);
        body.put("rooms", 3);
        body.put("expectedPrice", 1450000);
        body.putAll(changes);
        return mockMvc.perform(
                as(put("/api/v1/owner/properties/" + id), org, "OWNER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    @Test
    void theListingFollowsItsProperty_andImpossibleValuesAreRefused() throws Exception {
        String org = signup("0661000451");
        Long id = createProperty(org, "Appartement Malabata");
        Long annonceId = writeListing(org, id).get("id").asLong();

        for (Map<String, Object> wrong :
                List.<Map<String, Object>>of(
                        Map.of("surface", -40),
                        Map.of("surface", 0),
                        Map.of("rooms", -5),
                        Map.of("expectedPrice", -10))) {
            putProperty(org, id, wrong).andExpect(status().isBadRequest());
        }
        mockMvc.perform(
                        as(put("/api/v1/owner/properties/" + id + "/annonce"), org, "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"price\":-5}"))
                .andExpect(status().isBadRequest());
        assertThat(annonces.findById(annonceId).orElseThrow().getSurface()).isEqualTo(92.0);

        putProperty(org, id, Map.of("surface", 88.0, "rooms", 4, "district", "Marshan"))
                .andExpect(status().isOk());
        Annonce a = annonces.findById(annonceId).orElseThrow();
        assertThat(a.getSurface()).isEqualTo(88.0);
        assertThat(a.getRooms()).isEqualTo(4);
        assertThat(a.getAddress()).isEqualTo("Marshan");

        // En attente de modération : un prix de vente ne devient pas un loyer.
        addPhotos(org, id, 3);
        publish(org, id);
        putProperty(org, id, Map.of("transactionType", "RENT")).andExpect(status().isConflict());

        // Retirée, elle passe en location sans garder le prix de vente ni pouvoir partir sans prix.
        String url = "/api/v1/owner/properties/" + id + "/annonce";
        mockMvc.perform(as(post(url + "/withdraw"), org, "OWNER")).andExpect(status().isOk());
        putProperty(org, id, Map.of("transactionType", "RENT")).andExpect(status().isOk());
        assertThat(annonces.findById(annonceId).orElseThrow().getPrice()).isNull();
        mockMvc.perform(as(post(url + "/publish"), org, "OWNER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPhoneInTheListingBlocksItsPublication() throws Exception {
        String org = signup("0661000452");
        Long id = createProperty(org, "Appartement Malabata");
        writeListing(org, id);
        addPhotos(org, id, 3);
        String url = "/api/v1/owner/properties/" + id + "/annonce";
        String text =
                "Trois pièces de 92 m² au troisième étage, vue sur la baie, cuisine équipée et"
                        + " parking en sous-sol. Appelez le 06 61 22 33 44.";
        String body = objectMapper.writeValueAsString(Map.of("description", text));
        mockMvc.perform(
                        as(put(url), org, "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.blockers[0]")
                                .value(
                                        containsString("Retirez le téléphone")));
        mockMvc.perform(as(post(url + "/publish"), org, "OWNER"))
                .andExpect(status().isBadRequest());

        writeListing(org, id);
        publish(org, id);
        // Déjà envoyée : le numéro ne revient pas par une modification.
        mockMvc.perform(
                        as(put(url), org, "OWNER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void ownerAndProRoutesAreSealedFromEachOther() throws Exception {
        String org = signup("0661223344");
        Long propertyId = createProperty(org, "Appartement Malabata");

        mockMvc.perform(as(get("/api/v1/annonces"), org, "OWNER"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/dossiers"), org, "OWNER"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/owner/properties"), AGENCY, "PRO"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/owner/properties"), AGENCY, "ADMIN"))
                .andExpect(status().isForbidden());

        // Un jeton OWNER dont l'organisation n'est pas une organisation propriétaire est refusé.
        mockMvc.perform(as(get("/api/v1/owner/properties"), AGENCY, "OWNER"))
                .andExpect(status().isForbidden());

        // Un autre propriétaire ne voit pas ce bien.
        String other = signup("0677889900");
        mockMvc.perform(as(get("/api/v1/owner/properties/" + propertyId), other, "OWNER"))
                .andExpect(status().isNotFound());
        mockMvc.perform(as(get("/api/v1/owner/properties"), other, "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- lot T4 : retrait de l'annonce par le propriétaire ----------

    @Test
    void ownerWithdrawsTheirListing_pendingOrPublished_neverSomeoneElses() throws Exception {
        String org = signup("0661223355");
        Long propertyId = readyListing(org, "Appartement Malabata");
        String url = "/api/v1/owner/properties/" + propertyId + "/annonce/withdraw";

        // Sans annonce rédigée : rien à retirer.
        Long bare = createProperty(org, "Terrain sans annonce");
        mockMvc.perform(
                        as(
                                post("/api/v1/owner/properties/" + bare + "/annonce/withdraw"),
                                org,
                                "OWNER"))
                .andExpect(status().isNotFound());

        // En attente de modération : la demande de publication est annulée, l'annonce reste
        // brouillon.
        JsonNode pending = publish(org, propertyId);
        Long annonceId = pending.get("id").asLong();
        // Un autre propriétaire et une agence ne peuvent pas la retirer.
        String other = signup("0661223366");
        mockMvc.perform(as(post(url), other, "OWNER")).andExpect(status().isNotFound());
        mockMvc.perform(as(post(url), AGENCY, "ADMIN")).andExpect(status().isForbidden());

        mockMvc.perform(as(post(url), org, "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.moderationStatus").doesNotExist());
        mockMvc.perform(
                        as(
                                get("/api/v1/admin/moderation/owner-annonces"),
                                "ORG-001",
                                "SUPER_ADMIN"))
                .andExpect(jsonPath("$[?(@.id == " + annonceId + ")]").isEmpty());

        // Publiée (après modération) : suspendue, elle quitte le portail.
        publish(org, propertyId);
        mockMvc.perform(
                        as(
                                post(
                                        "/api/v1/admin/moderation/owner-annonces/"
                                                + annonceId
                                                + "/approve"),
                                "ORG-001",
                                "SUPER_ADMIN"))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId)).andExpect(status().isOk());
        mockMvc.perform(as(post(url), org, "OWNER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                .andExpect(status().isNotFound());

        // Rejouée : refusée proprement (pas d'erreur serveur), l'annonce reste suspendue.
        mockMvc.perform(as(post(url), org, "OWNER")).andExpect(status().is4xxClientError());
        mockMvc.perform(get("/api/v1/portal/annonces/" + annonceId))
                .andExpect(status().isNotFound());
    }

    // ---------- R-PROP-14 ----------

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("fileStorageStrategy")
    private com.example.backend.service.FileStorageStrategy storage;

    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void deletingTheAccount_erasesTheFiles_andFreesTheNumber() throws Exception {
        List<String> orgs = new ArrayList<>();
        try {
            String org = signup("0661998877");
            orgs.add(org);
            readyListing(org, "Appartement à effacer");
            List<String> paths =
                    jdbc.queryForList(
                            "SELECT storage_path FROM annonce_media WHERE org_id = ?",
                            String.class,
                            org);
            assertThat(paths).hasSize(3).allMatch(storage::exists);
            String url = "/api/v1/owner/account/deletion";
            mockMvc.perform(as(post(url + "/start"), org, "OWNER")).andExpect(status().isOk());
            String body =
                    objectMapper.writeValueAsString(
                            Map.of("code", sentCodes.get(sentCodes.size() - 1)));

            // Annuaire en panne : rien n'est effacé.
            doThrow(
                            new ResponseStatusException(
                                    HttpStatus.BAD_GATEWAY, "panne"))
                    .when(ownerDirectory)
                    .deleteOwner(any());
            mockMvc.perform(
                            as(post(url), org, "OWNER")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body))
                    .andExpect(status().isBadGateway());
            assertThat(paths).allMatch(storage::exists);
            assertThat(organizations.findByOrgId(org).orElseThrow().getClosedAt()).isNull();

            // Le code a servi : il en faut un nouveau.
            doNothing().when(ownerDirectory).deleteOwner(any());
            jdbc.update("DELETE FROM phone_verification WHERE phone = '+212661998877'");
            mockMvc.perform(as(post(url + "/start"), org, "OWNER")).andExpect(status().isOk());
            mockMvc.perform(
                            as(post(url), org, "OWNER")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            objectMapper.writeValueAsString(
                                                    Map.of(
                                                            "code",
                                                            sentCodes.get(sentCodes.size() - 1)))))
                    .andExpect(status().isNoContent());
            assertThat(paths).noneMatch(storage::exists);

            orgs.add(signup("0661998877"));
            assertThat(orgs.get(1)).isNotEqualTo(org);
        } finally {
            for (String org : orgs) {
                for (String table : List.of("audit_event", "organization")) {
                    jdbc.update("DELETE FROM " + table + " WHERE org_id = ?", org);
                }
            }
            jdbc.update("DELETE FROM phone_verification WHERE phone = '+212661998877'");
        }
    }
}
