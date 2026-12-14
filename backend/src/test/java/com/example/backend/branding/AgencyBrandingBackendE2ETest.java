package com.example.backend.branding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.AgencyProfileEntity;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.repository.AgencyProfileRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

/**
 * Lot 4 : la marque de l'agence (nom, logo, coordonnées) sur la fiche annonce et la page agence du
 * portail, dans les e-mails clients et sur la fiche imprimable.
 */
@BackendE2ETest
class AgencyBrandingBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "marque-agence";
    private static final String OTHER = "marque-autre";
    private static final String OWNER = "marque-particulier";

    private static final byte[] PNG =
            java.util.Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    @Autowired private OrganizationRepository organizations;
    @Autowired private AgencyProfileRepository agencyProfiles;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private AgencyEmailLayout emailLayout;

    private OrganizationEntity agency;
    private Annonce listing;

    @BeforeEach
    void setUp() throws Exception {
        agency = org(ORG, OrganizationEntity.TYPE_AGENCY, "Agence du Port");
        org(OTHER, OrganizationEntity.TYPE_AGENCY, "Autre Agence");
        org(OWNER, OrganizationEntity.TYPE_OWNER, "Karim");
        mockMvc.perform(
                        put("/api/v1/agency/identity")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtAs(ORG, "u-man", "MANAGER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"name\":\"Agence du Port\",\"addressLine\":\"12, avenue"
                                                + " Mohammed VI\",\"city\":\"Tanger\",\"phone\":\"0539"
                                                + " 00 11 22\",\"email\":\"contact@port.ma\","
                                                + "\"website\":\"port.ma\"}"))
                .andExpect(status().isOk());
        listing = published(ORG, null, "Appartement vue mer");
        published(OTHER, null, "Villa d'une autre agence");
    }

    private OrganizationEntity org(String orgId, String type, String name) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(type);
        o.setDisplayName(name);
        o.setVerified(true);
        return organizations.save(o);
    }

    private Annonce published(String orgId, String publisherKind, String title) {
        Annonce a =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(orgId)
                        .withTitle(title)
                        .withType(AnnonceType.SALE)
                        .withPrice(new BigDecimal("1250000"))
                        .withCurrency("MAD")
                        .withSurface(95.0)
                        .withCity("Tanger")
                        .withDescription("Lumineux.\n\nProche de la plage <et> du port.")
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        if (publisherKind != null) {
            a.setPublisherKind(publisherKind);
        }
        return a;
    }

    private void uploadLogo() throws Exception {
        mockMvc.perform(
                        multipart(HttpMethod.PUT, "/api/v1/agency/identity/logo")
                                .file(new MockMultipartFile("file", "logo", "image/png", PNG))
                                .header(TENANT_HEADER, ORG)
                                .with(jwtAs(ORG, "u-man", "MANAGER")))
                .andExpect(status().isOk());
    }

    private JsonNode json(String url) throws Exception {
        return objectMapper.readTree(
                mockMvc.perform(get(url))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    @Test
    void theListingShowsTheAgencyContactDetailsAndPageButNoInternalId() throws Exception {
        String key = organizations.findByOrgId(ORG).orElseThrow().getPublicKey();
        assertThat(key).hasSize(8);
        JsonNode a = json("/api/v1/portal/annonces/" + listing.getId()).get("agency");
        assertThat(a.get("name").asText()).isEqualTo("Agence du Port");
        assertThat(a.get("path").asText()).isEqualTo("/agences/agence-du-port-" + key);
        assertThat(a.get("phone").asText()).isEqualTo("0539 00 11 22");
        assertThat(a.get("email").asText()).isEqualTo("contact@port.ma");
        assertThat(a.get("website").asText()).isEqualTo("https://port.ma");
        assertThat(a.get("location").asText()).isEqualTo("12, avenue Mohammed VI, Tanger");
        assertThat(a.get("verified").asBoolean()).isTrue();
        assertThat(a.get("logoUrl").isNull()).isTrue();
        assertThat(a.toString()).doesNotContain(ORG);

        // Sans logo : 404 ; avec : servi sans authentification, adresse versionnée.
        mockMvc.perform(get("/api/v1/portal/agences/" + key + "/logo"))
                .andExpect(status().isNotFound());
        uploadLogo();
        String logoUrl =
                json("/api/v1/portal/annonces/" + listing.getId()).at("/agency/logoUrl").asText();
        assertThat(logoUrl).startsWith("/api/v1/portal/agences/" + key + "/logo?v=");
        mockMvc.perform(get(logoUrl))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG));
    }

    @Test
    void aPrivateOwnerHasNoAgencyCardAndNoPublicPage() throws Exception {
        Annonce own = published(OWNER, "OWNER", "Maison de Karim");
        JsonNode a = json("/api/v1/portal/annonces/" + own.getId());
        assertThat(a.get("agency").isNull()).isTrue();
        String ownerKey = organizations.findByOrgId(OWNER).orElseThrow().getPublicKey();
        mockMvc.perform(get("/api/v1/portal/agences/karim-" + ownerKey))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/agences/inconnue-zzzzzzzz"))
                .andExpect(status().isNotFound());
    }

    @Test
    void theAgencyPageShowsItsProfileAndOnlyItsListings() throws Exception {
        AgencyProfileEntity p = new AgencyProfileEntity();
        p.setOrgId(ORG);
        p.setDisplayName("Agence du Port");
        p.setDescription("Agence de quartier depuis 2012.");
        p.setLanguages("français,darija");
        p.setTransactions("SALE,RENT");
        agencyProfiles.save(p);
        String key = organizations.findByOrgId(ORG).orElseThrow().getPublicKey();

        // L'ancien nom dans l'adresse ne compte pas : la page renvoie l'adresse à jour.
        JsonNode page = json("/api/v1/portal/agences/ancien-nom-" + key);
        assertThat(page.get("path").asText()).isEqualTo("/agences/agence-du-port-" + key);
        assertThat(page.at("/agency/name").asText()).isEqualTo("Agence du Port");
        assertThat(page.get("description").asText()).isEqualTo("Agence de quartier depuis 2012.");
        assertThat(page.get("languages").toString()).contains("français", "darija");

        JsonNode results = json("/api/v1/portal/annonces?agency=agence-du-port-" + key);
        assertThat(results.get("totalElements").asInt()).isEqualTo(1);
        assertThat(results.at("/content/0/title").asText()).isEqualTo("Appartement vue mer");
        // Clé inconnue : aucune annonce, jamais tout le portail.
        assertThat(json("/api/v1/portal/annonces?agency=zzzzzzzz").get("totalElements").asInt())
                .isZero();
    }

    private org.springframework.test.web.servlet.ResultActions identity(String body)
            throws Exception {
        return mockMvc.perform(
                put("/api/v1/agency/identity")
                        .header(TENANT_HEADER, ORG)
                        .with(jwtAs(ORG, "u-man", "MANAGER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    @Test
    void theAgencyColoursReachItsPortalPageAndTooLightColoursAreRefused() throws Exception {
        identity("{\"name\":\"Agence du Port\",\"brandColor\":\"#1B4D3E\","
                        + "\"accentColor\":\"8a2be2\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").value("#1b4d3e"))
                .andExpect(jsonPath("$.accentColor").value("#8a2be2"));
        String key = organizations.findByOrgId(ORG).orElseThrow().getPublicKey();
        JsonNode page = json("/api/v1/portal/agences/agence-du-port-" + key);
        assertThat(page.at("/agency/brandColor").asText()).isEqualTo("#1b4d3e");
        assertThat(page.at("/agency/accentColor").asText()).isEqualTo("#8a2be2");

        // Un texte blanc sur un jaune clair ne se lit pas : refusé, rien n'est changé.
        identity("{\"name\":\"Agence du Port\",\"brandColor\":\"#ffd54f\"}")
                .andExpect(status().isBadRequest());
        identity("{\"name\":\"Agence du Port\",\"accentColor\":\"rouge\"}")
                .andExpect(status().isBadRequest());
        assertThat(organizations.findByOrgId(ORG).orElseThrow().getBrandColor())
                .isEqualTo("#1b4d3e");

        // Couleurs retirées : celles d'Atlas reviennent.
        identity("{\"name\":\"Agence du Port\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brandColor").doesNotExist());
        JsonNode cleared =
                json("/api/v1/portal/agences/agence-du-port-" + key).at("/agency/brandColor");
        assertThat(cleared.isNull() || cleared.isMissingNode()).isTrue();
    }

    @Test
    void renamingTheAgencyRenamesItsMarketplaceProfileToo() throws Exception {
        AgencyProfileEntity p = new AgencyProfileEntity();
        p.setOrgId(ORG);
        p.setDisplayName("Ancien nom");
        agencyProfiles.save(p);
        mockMvc.perform(
                        put("/api/v1/agency/identity")
                                .header(TENANT_HEADER, ORG)
                                .with(jwtAs(ORG, "u-man", "MANAGER"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Port Immobilier\"}"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.publicPath")
                                .value(
                                        org.hamcrest.Matchers.startsWith(
                                                "/agences/port-immobilier-")));
        assertThat(agencyProfiles.findByOrgId(ORG).orElseThrow().getDisplayName())
                .isEqualTo("Port Immobilier");
        assertThat(json("/api/v1/portal/annonces/" + listing.getId()).at("/agency/name").asText())
                .isEqualTo("Port Immobilier");
    }

    @Test
    void clientEmailsCarryTheLogoAndTheContactDetails() throws Exception {
        uploadLogo();
        Map<String, Object> payload = emailLayout.payload(ORG, "Bonjour Sara,\nmerci.");
        assertThat(payload.get("body")).isEqualTo("Bonjour Sara,\nmerci.");
        assertThat((String) payload.get("textBody"))
                .endsWith(
                        "-- \nAgence du Port\n12, avenue Mohammed VI, Tanger\n0539 00 11 22\ncontact@port.ma\nhttps://port.ma");
        assertThat((String) payload.get("htmlBody"))
                .contains("/api/v1/portal/agences/")
                .contains("/logo?v=")
                .contains("alt=\"Agence du Port\"")
                .contains("Bonjour Sara,<br>merci.");
        // Particulier ou organisation inconnue : texte seul, sans en-tête d'agence.
        assertThat((String) emailLayout.payload("inconnue", "Bonjour").get("htmlBody"))
                .doesNotContain("<img");
    }

    @Test
    void thePrintableSheetHasTheAgencyLetterheadAndStaysInsideTheAgency() throws Exception {
        uploadLogo();
        String html =
                mockMvc.perform(
                                get("/api/v1/annonces/" + listing.getId() + "/fiche")
                                        .header(TENANT_HEADER, ORG)
                                        .with(jwtAs(ORG, "u-agent", "PRO")))
                        .andExpect(status().isOk())
                        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                        .andReturn()
                        .getResponse()
                        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
                        .replaceAll("[\u00a0\u202f]", " ");
        assertThat(html)
                .contains("<header class=\"letterhead\">")
                .contains("<img src=\"data:image/png;base64,")
                .contains("Appartement vue mer")
                .contains("1 250 000 MAD")
                .contains("Proche de la plage &lt;et&gt; du port.")
                .contains("ATL-" + String.format("%06d", listing.getId()))
                .contains("0539 00 11 22");

        mockMvc.perform(
                        get("/api/v1/annonces/" + listing.getId() + "/fiche")
                                .header(TENANT_HEADER, OTHER)
                                .with(jwtAs(OTHER, "u-agent", "PRO")))
                .andExpect(status().isNotFound());
    }
}
