package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * SF-04, EX-DEM-026 (décisions D4 et D5) : une démo gagnée propose de créer l'agence avec une fiche
 * préremplie ; l'agence n'existe qu'après la confirmation du formulaire, garde le lien vers la démo
 * et une copie du profil, et une démo ne crée qu'une agence.
 */
@BackendE2ETest
class DemoAgencyBackendE2ETest extends BaseBackendE2ETest {

    /** Organisation de la plateforme en test ({@code atlas.portal.platform-org-id}). */
    private static final String PLATFORM = "ORG-001";

    private static final String FROM_DEMO = "/api/v1/admin/agencies/from-demo/";

    @Autowired private DossierRepository dossiers;
    @Autowired private OrganizationRepository organizations;
    @PersistenceContext private EntityManager entityManager;

    @MockitoBean private AgencyAdminDirectory directory;

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    private RequestPostProcessor team() {
        return asUser(PLATFORM, "equipe-1", "AGENT");
    }

    private RequestPostProcessor superAdmin() {
        return asUser(PLATFORM, "super-1", "SUPER_ADMIN");
    }

    @BeforeEach
    void directoryWorks() {
        when(directory.create(any())).thenReturn("kc-admin");
        when(directory.sendInvitation(anyString(), anyString())).thenReturn(true);
    }

    /** Demande de démo de la vitrine, avec son profil. */
    private long demoRequest(String phone) throws Exception {
        PortalLeadRequest r = new PortalLeadRequest();
        r.setName("Karim  Alaoui");
        r.setPhone(phone);
        r.setEmail("karim@detroit.ma");
        r.setRequestType("DEMO");
        r.setConsent(true);
        r.setDemo(
                new PortalLeadRequest.DemoDetails(
                        "Tanger", "agence", "4-10", "50-200", "agence", List.of("CRM & leads")));
        mockMvc.perform(
                        post("/api/v1/portal/leads")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(r)))
                .andExpect(status().isCreated());
        entityManager.flush();
        entityManager.clear();
        return dossiers.findAll().stream()
                .filter(d -> phone.equals(d.getLeadPhone()))
                .map(Dossier::getId)
                .findFirst()
                .orElseThrow();
    }

    private void move(long id, String statusCode) throws Exception {
        mockMvc.perform(
                        patch("/api/v1/dossiers/" + id + "/status")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(team())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"statusCode\":\"" + statusCode + "\"}"))
                .andExpect(status().isOk());
    }

    /** Qualifiée, démo planifiée avec son rendez-vous, réalisée. */
    private void untilDone(long id) throws Exception {
        move(id, "B2B_QUALIFIED");
        mockMvc.perform(
                        post("/api/v1/appointments")
                                .header(TENANT_HEADER, PLATFORM)
                                .with(team())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"dossierId\":"
                                                + id
                                                + ",\"startTime\":\""
                                                + OpenSlot.in(5, 10)
                                                + ":00\",\"endTime\":\""
                                                + OpenSlot.in(5, 11)
                                                + ":00\"}"))
                .andExpect(status().isCreated());
        entityManager.flush();
        entityManager.clear();
        move(id, "B2B_SCHEDULED");
        // L'heure de la démo est arrivée.
        dossiers.findById(id)
                .orElseThrow()
                .getAppointments()
                .forEach(
                        a -> {
                            a.setStartTime(java.time.LocalDateTime.now().minusMinutes(30));
                            a.setEndTime(java.time.LocalDateTime.now().plusMinutes(30));
                        });
        entityManager.flush();
        entityManager.clear();
        move(id, "B2B_DONE");
    }

    private ResultActions draft(long id, RequestPostProcessor user) throws Exception {
        return mockMvc.perform(get(FROM_DEMO + id).header(TENANT_HEADER, PLATFORM).with(user));
    }

    private ResultActions create(long demoId, String name) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("city", "Tanger");
        body.put("adminFirstName", "Karim");
        body.put("adminLastName", "Alaoui");
        body.put("adminEmail", "karim@detroit.ma");
        body.put("demoDossierId", demoId);
        return mockMvc.perform(
                post("/api/v1/admin/agencies")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(superAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    @Test
    void aWonDemo_proposesThePrefilledAgency_thenCreatesItOnceAfterConfirmation() throws Exception {
        long id = demoRequest("+212600710001");
        untilDone(id);

        // Pas encore gagnée : la fiche se lit, mais l'agence ne se crée pas.
        draft(id, superAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(false));
        create(id, "Agence du Détroit")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("DEMO_NOT_WON")));
        assertThat(organizations.findByDemoDossierId(id)).isEmpty();

        move(id, "B2B_WON");

        // Gagnée : fiche préremplie, et rien n'est créé tant que le formulaire n'est pas envoyé.
        draft(id, superAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.won").value(true))
                .andExpect(jsonPath("$.name").value(nullValue()))
                .andExpect(jsonPath("$.city").value("Tanger"))
                .andExpect(jsonPath("$.email").value("karim@detroit.ma"))
                .andExpect(jsonPath("$.adminFirstName").value("Karim"))
                .andExpect(jsonPath("$.adminLastName").value("Alaoui"))
                .andExpect(jsonPath("$.profile.actorType").value("agence"))
                .andExpect(jsonPath("$.agencyOrgId").value(nullValue()));
        assertThat(organizations.findByDemoDossierId(id)).isEmpty();

        String orgId =
                objectMapper
                        .readTree(
                                create(id, "Agence du Détroit")
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .get("orgId")
                        .asText();

        OrganizationEntity agency = organizations.findByOrgId(orgId).orElseThrow();
        assertThat(agency.getDemoDossierId()).isEqualTo(id);
        assertThat(agency.getDemoProfile())
                .containsEntry("city", "Tanger")
                .containsEntry("teamSize", "4-10")
                .containsEntry("needs", List.of("CRM & leads"));
        // Le profil reste aussi sur le dossier (décision D5).
        assertThat(dossiers.findById(id).orElseThrow().getLeadDetails())
                .containsEntry("actorType", "agence");

        // La fiche de l'agence montre la démo et son profil.
        mockMvc.perform(
                        get("/api/v1/admin/agencies/" + orgId)
                                .header(TENANT_HEADER, PLATFORM)
                                .with(superAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demo.dossierId").value(id))
                .andExpect(jsonPath("$.demo.profile.listingVolume").value("50-200"));

        // La démo montre son agence, et n'en crée pas une deuxième.
        draft(id, superAdmin())
                .andExpect(jsonPath("$.agencyOrgId").value(orgId))
                .andExpect(jsonPath("$.agencyName").value("Agence du Détroit"));
        create(id, "Agence du Détroit bis")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("DEMO_AGENCY_EXISTS")));
        assertThat(organizations.findAll())
                .filteredOn(o -> "Agence du Détroit bis".equals(o.getDisplayName()))
                .isEmpty();
    }

    @Test
    void onlyASuperAdminReadsTheDraft_andOnlyForADemoOfThePlatform() throws Exception {
        long id = demoRequest("+212600710002");

        // Toute l'équipe fait avancer les démos (D6), mais seule la console crée une agence.
        draft(id, team()).andExpect(status().isForbidden());
        draft(id, asUser(PLATFORM, "admin-1", "ADMIN")).andExpect(status().isForbidden());

        // Un dossier qui n'est pas une démo, ou inconnu : 404, et pas de création.
        long buyer =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(PLATFORM)
                        .withLeadName("Acheteur")
                        .withLeadPhone("+212600710003")
                        .persist()
                        .getId();
        draft(buyer, superAdmin())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail", containsString("DEMO_NOT_FOUND")));
        draft(999_999_999L, superAdmin()).andExpect(status().isNotFound());
        create(buyer, "Agence fantôme").andExpect(status().isNotFound());
        assertThat(organizations.findAll())
                .filteredOn(o -> "Agence fantôme".equals(o.getDisplayName()))
                .isEmpty();
    }
}
