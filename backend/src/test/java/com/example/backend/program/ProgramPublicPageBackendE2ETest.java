package com.example.backend.program;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.LotStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.LotReservationRepository;
import com.example.backend.repository.ProgramLotRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Programmes neufs côté acheteur : page publique d'un programme publié (lots, visite virtuelle d'un
 * hébergeur autorisé, vues comptées), réservation en ligne d'un lot disponible (lead + dossier «
 * Achat » de l'agence + réservation en attente, canal ONLINE), statistiques du programme.
 */
@BackendE2ETest
class ProgramPublicPageBackendE2ETest extends BaseBackendE2ETest {

    private static final String A = "ORG-NEUF-PUB-A";
    private static final String B = "ORG-NEUF-PUB-B";
    private static final String TOUR = "https://my.matterport.com/show/?m=AbCdEf12345";

    @Autowired private AgencyStates agencies;
    @Autowired private ProgramLotRepository lots;
    @Autowired private LotReservationRepository reservations;
    @Autowired private DossierRepository dossiers;
    @PersistenceContext private EntityManager em;

    private MockHttpServletRequestBuilder as(
            MockHttpServletRequestBuilder b, String org, String role) {
        return b.header(TENANT_HEADER, org).with(asUser(org, role.toLowerCase() + "-" + org, role));
    }

    private ResultActions send(MockHttpServletRequestBuilder b, Object body) throws Exception {
        return mockMvc.perform(
                b.contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    /** Comme {@code send}, derrière le serveur intermédiaire qui donne l'adresse du visiteur. */
    private ResultActions send(MockHttpServletRequestBuilder b, Object body, String visitorIp)
            throws Exception {
        return send(b.header("X-Forwarded-For", visitorIp), body);
    }

    private long id(ResultActions r) throws Exception {
        return objectMapper
                .readTree(r.andReturn().getResponse().getContentAsString())
                .get("id")
                .asLong();
    }

    private long program() throws Exception {
        return id(
                send(
                                as(post("/api/v1/programs"), A, "ADMIN"),
                                Map.of("name", "Résidence Malabata", "city", "Tanger"))
                        .andExpect(status().isCreated()));
    }

    private long lot(long program, String number, int price) throws Exception {
        return id(
                send(
                                as(post("/api/v1/programs/" + program + "/lots"), A, "ADMIN"),
                                Map.of("lotNumber", number, "type", "APARTMENT", "price", price))
                        .andExpect(status().isCreated()));
    }

    private Map<String, Object> visitor(String name) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("phone", "+212600112233");
        m.put("email", "acheteur@exemple.ma");
        m.put("consent", true);
        return m;
    }

    @Test
    void publishedProgram_isPublic_countsViews_andAcceptsAnOnlineReservation() throws Exception {
        long p = program();
        long l1 = lot(p, "A1", 900000);
        long l2 = lot(p, "A2", 750000);

        // Visite virtuelle : hébergeur autorisé seulement, en https.
        send(
                        as(patch("/api/v1/programs/" + p), A, "ADMIN"),
                        Map.of("virtualTourUrl", "http://my.matterport.com/show/?m=x"))
                .andExpect(status().isBadRequest());
        send(
                        as(patch("/api/v1/programs/" + p), A, "ADMIN"),
                        Map.of("virtualTourUrl", "https://evil.example.com/tour"))
                .andExpect(status().isBadRequest());
        send(
                        as(patch("/api/v1/programs/" + p), A, "ADMIN"),
                        Map.of("virtualTourUrl", TOUR, "description", "Vue mer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.virtualTourUrl").value(TOUR));
        send(
                        as(patch("/api/v1/programs/" + p + "/lots/" + l1), A, "ADMIN"),
                        Map.of("virtualTourUrl", "https://kuula.co/share/collection/7abc"))
                .andExpect(status().isOk());
        // Autre agence : 404 ; lecture seule : 402.
        send(as(patch("/api/v1/programs/" + p), B, "ADMIN"), Map.of("description", "x"))
                .andExpect(status().isNotFound());
        agencies.readOnly(A);
        mockMvc.perform(as(post("/api/v1/programs/" + p + "/publish"), A, "ADMIN"))
                .andExpect(status().isPaymentRequired());
        agencies.active(A);

        // Brouillon : invisible sur le portail.
        mockMvc.perform(get("/api/v1/portal/programmes/" + p)).andExpect(status().isNotFound());
        mockMvc.perform(as(post("/api/v1/programs/" + p + "/publish"), A, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        em.flush();
        em.clear();

        mockMvc.perform(get("/api/v1/portal/programmes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + p + ")].name").value("Résidence Malabata"));
        mockMvc.perform(get("/api/v1/portal/programmes/" + p))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.virtualTourUrl").value(TOUR))
                .andExpect(jsonPath("$.lots.length()").value(2))
                .andExpect(
                        jsonPath("$.lots[?(@.lotNumber == 'A1')].virtualTourUrl")
                                .value("https://kuula.co/share/collection/7abc"))
                .andExpect(jsonPath("$.lots[0].status").value("AVAILABLE"));

        // Réservation en ligne : consentement exigé, puis lead + réservation en attente.
        Map<String, Object> noConsent = visitor("Karim T.");
        noConsent.put("consent", false);
        send(post("/api/v1/portal/programmes/" + p + "/lots/" + l2 + "/reservations"), noConsent)
                .andExpect(status().isBadRequest());
        send(
                        post("/api/v1/portal/programmes/" + p + "/lots/" + l2 + "/reservations"),
                        visitor("Karim T."),
                        "203.0.113.9")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lotNumber").value("A2"))
                .andExpect(jsonPath("$.expiryDate").exists());
        em.flush();
        em.clear();
        assertThat(lots.findById(l2).orElseThrow().getStatus()).isEqualTo(LotStatus.RESERVED);
        var resa = reservations.findByLotId(l2).get(0);
        assertThat(resa.getChannel()).isEqualTo("ONLINE");
        assertThat(resa.getOrgId()).isEqualTo(A);
        Dossier lead = dossiers.findById(resa.getDossier().getId()).orElseThrow();
        assertThat(lead.getOrgId()).isEqualTo(A);
        assertThat(lead.getLeadName()).isEqualTo("Karim T.");
        assertThat(lead.getLeadSource()).isEqualTo("PORTAIL");
        assertThat(lead.getCaseType()).isEqualTo("CRM_LEAD_BUY");
        // R-POR-03 : la preuve de l'accord garde l'adresse du visiteur.
        assertThat(
                        em.createQuery(
                                        "SELECT c FROM ConsentementEntity c WHERE"
                                                + " c.dossier.id = :id",
                                        com.example.backend.entity.ConsentementEntity.class)
                                .setParameter("id", lead.getId())
                                .getResultList())
                .isNotEmpty()
                .allSatisfy(c -> assertThat(c.getMeta()).containsEntry("ipAddress", "203.0.113.9"));

        // Lot déjà pris : 409 ; lot d'un autre programme : 404.
        send(
                        post("/api/v1/portal/programmes/" + p + "/lots/" + l2 + "/reservations"),
                        visitor("Second"))
                .andExpect(status().isConflict());
        long other = program();
        long l3 = lot(other, "Z1", 500000);
        send(
                        post("/api/v1/portal/programmes/" + p + "/lots/" + l3 + "/reservations"),
                        visitor("Égaré"))
                .andExpect(status().isNotFound());

        // Statistiques du programme (agence seulement).
        mockMvc.perform(as(get("/api/v1/programs/" + p + "/stats"), A, "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.views").value(1))
                .andExpect(jsonPath("$.onlineReservations").value(1))
                .andExpect(jsonPath("$.pendingReservations").value(1))
                .andExpect(jsonPath("$.lotsSold").value(0))
                .andExpect(jsonPath("$.lotsAvailable").value(1));
        mockMvc.perform(as(get("/api/v1/programs/" + p + "/stats"), B, "ADMIN"))
                .andExpect(status().isNotFound());

        // Dépublié : la page et la réservation disparaissent.
        mockMvc.perform(as(post("/api/v1/programs/" + p + "/unpublish"), A, "ADMIN"))
                .andExpect(status().isOk());
        em.flush();
        em.clear();
        mockMvc.perform(get("/api/v1/portal/programmes/" + p)).andExpect(status().isNotFound());
        send(
                        post("/api/v1/portal/programmes/" + p + "/lots/" + l1 + "/reservations"),
                        visitor("Tard"))
                .andExpect(status().isNotFound());
    }
}
