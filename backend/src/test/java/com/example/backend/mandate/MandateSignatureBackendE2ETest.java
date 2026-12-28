package com.example.backend.mandate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entity.DocumentEntity;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.owner.OtpSender;
import com.example.backend.repository.DocumentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.MandateSignatureRepository;
import com.example.backend.repository.OrganizationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lot B, reste à faire : document de mandat généré depuis le modèle et signature électronique
 * simple en ligne (spec 13, UC-P7 étape 4).
 */
@BackendE2ETest
class MandateSignatureBackendE2ETest extends BaseBackendE2ETest {

    private static final String OWNER = "OWN-sig0000001";
    private static final String OWNER_PHONE = "+212661000555";
    private static final String A = "ORG-SIG-A";
    private static final String B = "ORG-SIG-B";

    @Autowired private OrganizationRepository organizations;
    @Autowired private DossierRepository dossiers;
    @Autowired private DocumentRepository documents;
    @Autowired private MandateSignatureRepository signatures;
    @Autowired private EntitlementService entitlements;
    @Autowired private MandateSignatureService signatureService;
    @Autowired private OrgScope orgScope;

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
                            return "WHATSAPP";
                        });
        OrganizationEntity owner = new OrganizationEntity();
        owner.setOrgId(OWNER);
        owner.setOrgType(OrganizationEntity.TYPE_OWNER);
        owner.setDisplayName("Karim <b>B.</b>");
        owner.setOwnerUserId("kc-owner-sig");
        owner.setOwnerPhone(OWNER_PHONE);
        organizations.save(owner);
        agency(A, "Agence du Détroit");
        agency(B, "Tanger Immo Conseil");
        propertyId = createProperty();
    }

    @AfterEach
    void tearDown() {
        com.example.backend.util.TenantContext.clear();
        ReflectionTestUtils.setField(signatureService, "allowUnvalidatedTemplate", true);
    }

    // ------------------------------------------------------------------ helpers

    private void agency(String org, String name) throws Exception {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(org);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName(name);
        o.setVerified(true);
        o.setVerificationRc("RC 98765 Tanger");
        o.setVerificationIce("001122334000055");
        organizations.save(o);
        json(
                        as(put("/api/v1/agency/marketplace-profile"), org, "admin-" + org, "ADMIN"),
                        Map.of("displayName", name, "transactions", List.of("SALE")))
                .andExpect(status().isOk());
        Map<String, Object> zone = new HashMap<>();
        zone.put("city", "Tanger");
        zone.put("district", null);
        json(
                        as(
                                put("/api/v1/agency/marketplace-profile/zones"),
                                org,
                                "admin-" + org,
                                "ADMIN"),
                        List.of(zone))
                .andExpect(status().isOk());
    }

    private <T extends MockHttpServletRequestBuilder> T as(
            T builder, String org, String subject, String... roles) {
        builder.header(TENANT_HEADER, org)
                .header(CORRELATION_ID_HEADER, "sig-test")
                .header("User-Agent", "JUnit");
        builder.with(jwtAs(org, subject, roles));
        return builder;
    }

    private <T extends MockHttpServletRequestBuilder> T owner(T builder) {
        return as(builder, OWNER, "kc-owner-sig", "OWNER");
    }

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
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Villa Achakar");
        body.put("transactionType", "SALE");
        body.put("propertyType", "Villa");
        body.put("city", "Tanger");
        body.put("district", "Achakar");
        body.put("address", "5 avenue des Pins");
        body.put("surface", 240.0);
        body.put("rooms", 6);
        body.put("expectedPrice", 4200000);
        body.put("landTitleNumber", "TF 55555/06");
        return read(json(owner(post("/api/v1/owner/properties")), body)
                        .andExpect(status().isCreated()))
                .get("id")
                .asLong();
    }

    /** Demande, proposition exclusive de A (3 mois, 2,5 %, partagée), acceptation : mandat. */
    private JsonNode mandate() throws Exception {
        Long requestId =
                read(json(
                                        owner(post("/api/v1/owner/mandate-requests")),
                                        Map.of(
                                                "propertyId",
                                                propertyId,
                                                "mandateTypes",
                                                List.of("SIMPLE", "EXCLUSIVE")))
                                .andExpect(status().isOk()))
                        .get("id")
                        .asLong();
        Long proposalId =
                read(json(
                                        agent(
                                                post(
                                                        "/api/v1/marketplace/requests/"
                                                                + requestId
                                                                + "/proposals"),
                                                A),
                                        Map.of(
                                                "mandateType", "EXCLUSIVE",
                                                "durationMonths", 3,
                                                "commissionKind", "PERCENT",
                                                "commissionValue", 2.5,
                                                "commissionPayer", "SHARED"))
                                .andExpect(status().isOk()))
                        .get("myProposal")
                        .get("id")
                        .asLong();
        mockMvc.perform(owner(post("/api/v1/owner/proposals/" + proposalId + "/accept/start")))
                .andExpect(status().isOk());
        return read(
                json(
                                owner(post("/api/v1/owner/proposals/" + proposalId + "/accept")),
                                Map.of("code", lastCode()))
                        .andExpect(status().isOk()));
    }

    private String lastCode() {
        return sentCodes.get(sentCodes.size() - 1);
    }

    private JsonNode ownerDocument(Long id) throws Exception {
        return read(
                mockMvc.perform(owner(get("/api/v1/owner/mandates/" + id + "/document")))
                        .andExpect(status().isOk()));
    }

    private ResultActions ownerSign(Long id, String sha) throws Exception {
        mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("WHATSAPP"));
        Map<String, Object> body = new HashMap<>();
        body.put("code", lastCode());
        body.put("documentSha256", sha);
        return json(owner(post("/api/v1/owner/mandates/" + id + "/signature")), body);
    }

    private ResultActions agencySign(Long id, String sha, boolean consent) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("consent", consent);
        body.put("documentSha256", sha);
        return json(agent(post("/api/v1/marketplace/mandates/" + id + "/signature"), A), body);
    }

    // ------------------------------------------------------------------ document

    @Test
    void document_generatedFromMandate_frozen_sameForBothParties_escaped() throws Exception {
        Long id = mandate().get("id").asLong();

        JsonNode doc = ownerDocument(id);
        String html = doc.get("html").asText();
        assertThat(html)
                .contains("Mandat de vente exclusif")
                .contains("Karim &lt;b&gt;B.&lt;/b&gt;")
                .doesNotContain("<b>B.</b>")
                .contains("Agence du Détroit, RC 98765 Tanger, ICE 001122334000055")
                .contains("TF 55555/06")
                .contains("4 200 000 MAD")
                .contains("2,5 % du prix de vente effectif")
                .contains("du vendeur et de l&#39;acquéreur, à parts égales")
                .contains("3 mois")
                .contains("sans reconduction")
                .contains("loi n° 31-18")
                .contains("loi n° 09-08")
                .contains("Modèle en attente de validation par un juriste");
        assertThat(doc.get("templateVersion").asText())
                .isEqualTo(MandateDocumentService.TEMPLATE_VERSION);
        assertThat(doc.get("signed").asBoolean()).isFalse();
        String sha = doc.get("documentSha256").asText();
        assertThat(sha).hasSize(64).isEqualTo(MandateDocumentService.sha256(html));

        // Figé : relu par le propriétaire puis par l'agence, c'est le même document.
        assertThat(ownerDocument(id).get("documentSha256").asText()).isEqualTo(sha);
        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/document"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentSha256").value(sha));

        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/signature"), A))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("ONLINE"))
                .andExpect(jsonPath("$.canSignOnline").value(true))
                .andExpect(jsonPath("$.level").value("SIMPLE"))
                .andExpect(jsonPath("$.templateValidated").value(false))
                .andExpect(jsonPath("$.completed").value(false));
    }

    @Test
    void otherAgency_cannotReadOrSign() throws Exception {
        Long id = mandate().get("id").asLong();
        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/document"), B))
                .andExpect(status().isNotFound());
        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/signature"), B))
                .andExpect(status().isNotFound());
        json(
                        agent(post("/api/v1/marketplace/mandates/" + id + "/signature"), B),
                        Map.of("consent", true, "documentSha256", "x"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ signature

    @Test
    void ownerThenAgency_mandateActive_dossierSigned_signedDocumentFiled() throws Exception {
        Long id = mandate().get("id").asLong();
        // L'identifiant du dossier n'est donné qu'à l'agence.
        Long dossierId =
                read(mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id), A)))
                        .get("dossierId")
                        .asLong();
        String sha = ownerDocument(id).get("documentSha256").asText();

        ownerSign(id, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerSignedAt").isNotEmpty())
                .andExpect(jsonPath("$.agencySignedAt").isEmpty())
                .andExpect(jsonPath("$.completed").value(false));
        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id), A))
                .andExpect(jsonPath("$.status").value("MANDATE_PENDING_SIGNATURE"));

        // Une partie ne signe qu'une fois.
        mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                .andExpect(status().isConflict());

        agencySign(id, sha, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.agencySignerName").isNotEmpty())
                .andExpect(jsonPath("$.signedDocumentSha256").isNotEmpty());

        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id), A))
                .andExpect(jsonPath("$.status").value("MANDATE_ACTIVE"))
                .andExpect(jsonPath("$.signedAt").isNotEmpty());
        assertThat(orgScope.as(A, () -> dossiers.findById(dossierId)).orElseThrow().getStatusCode())
                .isEqualTo("CRM_MANDATE_SIGNED");

        List<DocumentEntity> filed = orgScope.as(A, () -> documents.findByDossierId(dossierId));
        assertThat(filed)
                .anySatisfy(
                        d -> {
                            assertThat(d.getCategory())
                                    .isEqualTo(MandateSignatureService.DOCUMENT_CATEGORY);
                            assertThat(d.getFileName()).isEqualTo("mandat-" + id + "-signe.html");
                            assertThat(d.getOrgId()).isEqualTo(A);
                        });

        JsonNode signed = ownerDocument(id);
        assertThat(signed.get("signed").asBoolean()).isTrue();
        assertThat(signed.get("documentSha256").asText()).isEqualTo(sha);
        assertThat(signed.get("html").asText())
                .contains("Annexe · Preuves de signature électronique")
                .contains(sha)
                .contains("+212•••••••55")
                .contains("WHATSAPP")
                .contains("Ce n&#39;est pas une signature électronique qualifiée");

        assertThat(signatures.findAll())
                .filteredOn(s -> s.getMandateId().equals(id))
                .hasSize(2)
                .allSatisfy(
                        s -> {
                            assertThat(s.getDocumentSha256()).isEqualTo(sha);
                            assertThat(s.getSignatureLevel()).isEqualTo("SIMPLE");
                            assertThat(s.getUserAgent()).isEqualTo("JUnit");
                            assertThat(s.getConsentText()).isNotBlank();
                        });

        // Mandat actif : plus de signature en ligne.
        agencySign(id, sha, true).andExpect(status().isConflict());
    }

    @Test
    void agencyThenOwner_alsoCompletes() throws Exception {
        Long id = mandate().get("id").asLong();
        String sha = ownerDocument(id).get("documentSha256").asText();

        agencySign(id, sha, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));
        agencySign(id, sha, true).andExpect(status().isConflict());

        ownerSign(id, sha)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true));
        mockMvc.perform(owner(get("/api/v1/owner/mandates/" + id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mandate.status").value("MANDATE_ACTIVE"));
    }

    @Test
    void wrongCode_wrongDocument_noConsent_areRefused_andNothingIsRecorded() throws Exception {
        Long id = mandate().get("id").asLong();
        String sha = ownerDocument(id).get("documentSha256").asText();

        mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                .andExpect(status().isOk());
        json(
                        owner(post("/api/v1/owner/mandates/" + id + "/signature")),
                        Map.of(
                                "code",
                                "000000".equals(lastCode()) ? "111111" : "000000",
                                "documentSha256",
                                sha))
                .andExpect(status().isBadRequest());
        json(
                        owner(post("/api/v1/owner/mandates/" + id + "/signature")),
                        Map.of("code", lastCode(), "documentSha256", "0".repeat(64)))
                .andExpect(status().isConflict());
        agencySign(id, sha, false).andExpect(status().isBadRequest());
        agencySign(id, null, true).andExpect(status().isConflict());

        assertThat(signatures.findAll()).noneMatch(s -> s.getMandateId().equals(id));
    }

    @Test
    void esignDisabled_paperOnly_declaredSignatureStillWorks() throws Exception {
        Long id = mandate().get("id").asLong();
        entitlements.setEnabled(A, "addon.esign", false);
        try {
            mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/signature"), A))
                    .andExpect(jsonPath("$.mode").value("PAPER"))
                    .andExpect(jsonPath("$.canSignOnline").value(false))
                    .andExpect(jsonPath("$.blockedReason").value("ESIGN_DISABLED"));
            String sha = ownerDocument(id).get("documentSha256").asText();
            agencySign(id, sha, true)
                    .andExpect(status().isConflict())
                    .andExpect(
                            jsonPath("$.detail")
                                    .value(org.hamcrest.Matchers.containsString("ESIGN_DISABLED")));
            mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                    .andExpect(status().isConflict());

            mockMvc.perform(agent(post("/api/v1/marketplace/mandates/" + id + "/signed"), A))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("MANDATE_ACTIVE"));
        } finally {
            entitlements.setEnabled(A, "addon.esign", true);
        }
    }

    @Test
    void withoutTheAgencyRcAndIce_nobodySigns_thenTheDocumentIsRebuilt() throws Exception {
        Long id = mandate().get("id").asLong();
        OrganizationEntity a = organizations.findByOrgId(A).orElseThrow();
        a.setVerificationRc(null);
        a.setVerificationIce(" ");
        organizations.saveAndFlush(a);

        JsonNode incomplete = ownerDocument(id);
        assertThat(incomplete.get("html").asText()).contains("RC <mark>").contains("ICE <mark>");
        String sha = incomplete.get("documentSha256").asText();
        mockMvc.perform(agent(get("/api/v1/marketplace/mandates/" + id + "/signature"), A))
                .andExpect(jsonPath("$.canSignOnline").value(false))
                .andExpect(jsonPath("$.blockedReason").value("AGENCY_IDENTITY_MISSING"));
        agencySign(id, sha, true).andExpect(status().isConflict());
        mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                .andExpect(status().isConflict());

        // Un agent ne donne pas l'identité de l'agence ; l'administrateur, une seule fois.
        String url = "/api/v1/agency/marketplace-profile/verification";
        Map<String, Object> body = Map.of("rc", "RC 4321 Tanger", "ice", "009988776000011");
        json(agent(post(url), A), body).andExpect(status().isForbidden());
        json(as(post(url), A, "admin-" + A, "ADMIN"), Map.of("rc", "RC 4321", "ice", "12"))
                .andExpect(status().isBadRequest());
        json(
                        as(post(url), A, "admin-" + A, "ADMIN"),
                        Map.of("rc", "RC :", "ice", "009988776000011"))
                .andExpect(status().isBadRequest());
        json(as(post(url), A, "admin-" + A, "ADMIN"), body).andExpect(status().isOk());
        assertThat(organizations.findByOrgId(A).orElseThrow().isVerified()).isTrue();
        json(as(post(url), A, "admin-" + A, "ADMIN"), body).andExpect(status().isConflict());

        // L'ancien document ne se signe plus ; le nouveau, complet, oui.
        agencySign(id, sha, true).andExpect(status().isConflict());
        JsonNode complete = ownerDocument(id);
        assertThat(complete.get("html").asText())
                .contains("RC 4321 Tanger, ICE 009988776000011")
                .doesNotContain("RC <mark>");
        String newSha = complete.get("documentSha256").asText();
        assertThat(newSha).isNotEqualTo(sha);
        agencySign(id, newSha, true).andExpect(status().isOk());
        // Signé par une partie : figé.
        assertThat(ownerDocument(id).get("documentSha256").asText()).isEqualTo(newSha);
    }

    @Test
    void unvalidatedTemplate_refusedOutsideDemo() throws Exception {
        Long id = mandate().get("id").asLong();
        ReflectionTestUtils.setField(signatureService, "allowUnvalidatedTemplate", false);
        String sha = ownerDocument(id).get("documentSha256").asText();
        mockMvc.perform(owner(get("/api/v1/owner/mandates/" + id + "/signature")))
                .andExpect(jsonPath("$.mode").value("ONLINE"))
                .andExpect(jsonPath("$.canSignOnline").value(false))
                .andExpect(jsonPath("$.blockedReason").value("TEMPLATE_NOT_VALIDATED"));
        agencySign(id, sha, true).andExpect(status().isConflict());
        mockMvc.perform(owner(post("/api/v1/owner/mandates/" + id + "/signature/start")))
                .andExpect(status().isConflict());
    }
}
