package com.example.backend.listing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.AnnonceMedia;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Liste « à vérifier », travail en cours sur une page d'annonces et activité d'un bien. */
@BackendE2ETest
class ListingWorkBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "org-work";
    private static final String OTHER = "org-work-autre";

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AnnonceDossierMatchRepository matches;
    @Autowired private EntityManager em;

    private ResultActions as(String role, MockHttpServletRequestBuilder request) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                request.header(TENANT_HEADER, ORG)
                        .with(asUser(ORG, "user-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private Annonce annonce(String org, String title) {
        return data.annonceBuilder()
                .withOrgId(org)
                .withTitle(title)
                .withStatus(AnnonceStatus.DRAFT)
                .persist();
    }

    private Annonce signal(Annonce a, String fraud, Long duplicateOf, String duplicate) {
        a.setFraudStatut(fraud);
        a.setFraudScore("FRAUDULEUX".equals(fraud) ? 60 : 30);
        a.setDuplicateOfId(duplicateOf);
        a.setDuplicateStatut(duplicate);
        a.setDuplicateSimilarity(duplicate != null ? 96.0 : null);
        return annonces.saveAndFlush(a);
    }

    private AnnonceDossierMatch buyer(Annonce a, String name) {
        Dossier d = data.dossierBuilder().withOrgId(a.getOrgId()).withLeadName(name).persist();
        AnnonceDossierMatch m = new AnnonceDossierMatch();
        m.setOrgId(a.getOrgId());
        m.setAnnonceId(a.getId());
        m.setDossierId(d.getId());
        m.setScore(80);
        m.setStatus("SEEN");
        return matches.save(m);
    }

    private AppointmentEntity visit(Dossier d, int inDays) {
        LocalDateTime start = LocalDateTime.now().plusDays(inDays).withNano(0);
        return data.appointmentBuilder()
                .withOrgId(d.getOrgId())
                .withDossier(d)
                .withStatus(AppointmentStatus.SCHEDULED)
                .withTimeRange(start, start.plusHours(1))
                .persist();
    }

    @Test
    void filtreLesAnnoncesAVerifierDeLAgence() throws Exception {
        annonce(ORG, "Sans souci");
        Annonce kept = annonce(ORG, "L'original");
        signal(annonce(ORG, "Doublon"), "SAIN", kept.getId(), "DOUBLON_CERTAIN");
        signal(annonce(ORG, "Prix étrange"), "FRAUDULEUX", null, null);
        signal(annonce(OTHER, "Ailleurs"), "FRAUDULEUX", null, null);
        Annonce archived = signal(annonce(ORG, "Archivée"), "SUSPECT", null, null);
        archived.setStatus(AnnonceStatus.ARCHIVED);
        annonces.saveAndFlush(archived);

        as("AGENT", get("/api/v1/annonces?toCheck=true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].title", contains("Doublon", "Prix étrange")))
                .andExpect(jsonPath("$.content[0].toCheck").value(true));
        as("AGENT", get("/api/v1/annonces"))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content[0].toCheck").value(false));
    }

    @Test
    void unManagerValideUnSimpleSoupconPuisUnSignalPlusGraveRevient() throws Exception {
        Annonce a = signal(annonce(ORG, "Studio très grand"), "SUSPECT", null, null);
        String url = "/api/v1/annonces/" + a.getId() + "/trust/override";
        String body =
                objectMapper.writeValueAsString(Map.of("reason", "Plateau vérifié sur place"));

        as("AGENT", post(url).content(body)).andExpect(status().isForbidden());
        as("MANAGER", post(url).content(body)).andExpect(status().isOk());
        assertThat(annonces.findById(a.getId()).orElseThrow().isToCheck()).isFalse();

        signal(annonces.findById(a.getId()).orElseThrow(), "FRAUDULEUX", null, null);
        as("AGENT", get("/api/v1/annonces?toCheck=true"))
                .andExpect(jsonPath("$.content[*].title", contains("Studio très grand")));
        as("MANAGER", get("/api/v1/annonces/" + a.getId() + "/publication"))
                .andExpect(
                        jsonPath("$.transitions[0].blockers[?(@.code=='FRAUD_SUSPECTED')]")
                                .exists());
    }

    @Test
    void archiverUnDesDeuxDoublonsLibereLAutre() throws Exception {
        Annonce first = annonce(ORG, "Appartement Iberia");
        Annonce second = annonce(ORG, "Appartement Iberia bis");
        signal(first, "SAIN", second.getId(), "DOUBLON_CERTAIN");
        signal(second, "SAIN", first.getId(), "DOUBLON_CERTAIN");

        as(
                        "AGENT",
                        post("/api/v1/annonces/" + second.getId() + "/transitions")
                                .content("{\"transitionCode\":\"ANN_T_ARCHIVE\"}"))
                .andExpect(status().isOk());

        em.flush();
        Annonce kept = annonces.findById(first.getId()).orElseThrow();
        assertThat(kept.getDuplicateOfId()).isNull();
        assertThat(kept.getDuplicateStatut()).isNull();
        assertThat(kept.isToCheck()).isFalse();
    }

    @Test
    void chercheParNumeroEtParQuartier() throws Exception {
        Annonce a = annonce(ORG, "Villa");
        a.setDistrict("Achakar");
        annonces.saveAndFlush(a);
        Annonce foreign = annonce(OTHER, "Ailleurs");

        for (String q : new String[] {"achakar", "#" + a.getId(), "" + a.getId()}) {
            as("AGENT", get("/api/v1/annonces").param("q", q))
                    .andExpect(jsonPath("$.content[*].id", contains(a.getId().intValue())));
        }
        as("AGENT", get("/api/v1/annonces").param("q", "#" + foreign.getId()))
                .andExpect(jsonPath("$.content", hasSize(0)));
    }

    @Test
    void compteLeTravailDUnePageDAnnonces() throws Exception {
        Annonce a = annonce(ORG, "Appartement vue mer");
        Annonce foreign = annonce(OTHER, "Ailleurs");
        a.setPhotos(null);
        AnnonceMedia photo = new AnnonceMedia();
        photo.setOrgId(ORG);
        photo.setAnnonceId(a.getId());
        photo.setMediaType(AnnonceMedia.TYPE_PHOTO);
        photo.setSource(AnnonceMedia.SOURCE_UPLOAD);
        photo.setPosition(0);
        photo.setAnalysisStatus(AnnonceMedia.STATUS_PENDING);
        em.persist(photo);
        buyer(a, "Pas encore prévenu");
        AnnonceDossierMatch answered = buyer(a, "A répondu");
        answered.setPitchedAt(LocalDateTime.now().minusDays(1));
        answered.setReplyIntent("VISITE");
        AnnonceDossierMatch refused = buyer(a, "Pas intéressé");
        refused.setPitchedAt(LocalDateTime.now().minusDays(1));
        refused.setReplyIntent("PAS_INTERESSE");
        AnnonceDossierMatch planned = buyer(a, "Visite planifiée");
        planned.setReplyIntent("VISITE");
        Dossier visitor = em.find(Dossier.class, planned.getDossierId());
        AppointmentEntity soon = visit(visitor, 2);
        planned.setVisitAppointmentId(soon.getId());
        buyer(a, "Écarté").setStatus("DISMISSED");
        String start = soon.getStartTime().toString();

        as(
                        "AGENT",
                        get("/api/v1/annonces/work")
                                .param("ids", a.getId() + "," + foreign.getId() + ",999999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].annonceId").value(a.getId()))
                .andExpect(jsonPath("$[0].buyers").value(4))
                .andExpect(jsonPath("$[0].toNotify").value(1))
                .andExpect(jsonPath("$[0].repliesToHandle").value(1))
                .andExpect(
                        jsonPath(
                                "$[0].nextVisit",
                                org.hamcrest.Matchers.startsWith(start.substring(0, 16))))
                .andExpect(jsonPath("$[0].missing").isNotEmpty())
                .andExpect(
                        jsonPath("$[0].photo")
                                .value(
                                        "/api/v1/annonces/"
                                                + a.getId()
                                                + "/media/"
                                                + photo.getId()
                                                + "/content"));

        as("AGENT", get("/api/v1/annonces/work").param("ids", "1,".repeat(51)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void montreVisitesEtDemandesDuBien() throws Exception {
        Annonce a = annonce(ORG, "Villa Achakar");
        Dossier lead =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withAnnonceId(a.getId())
                        .withLeadName("Leïla")
                        .withLeadSource("PORTAIL")
                        .withNotes("[Demande d'information]\nLibre en janvier ?")
                        .persist();
        data.dossierBuilder()
                .withOrgId(ORG)
                .withAnnonceId(a.getId())
                .withLeadName("Venue en agence")
                .withLeadSource("WALK_IN")
                .persist();
        AppointmentEntity v = visit(lead, 1);
        v.setAssignedTo("user-agent");
        // La visite d'une collègue : son heure seulement.
        Dossier hers =
                data.dossierBuilder()
                        .withOrgId(ORG)
                        .withAnnonceId(a.getId())
                        .withLeadName("Cliente Discrète")
                        .withLeadSource("WALK_IN")
                        .persist();
        visit(hers, 2).setAssignedTo("membre-2");

        as("AGENT", get("/api/v1/annonces/" + a.getId() + "/activity"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.visits", hasSize(2)))
                .andExpect(jsonPath("$.visits[1].startTime").exists())
                .andExpect(jsonPath("$.visits[1].appointmentId").doesNotExist())
                .andExpect(jsonPath("$.visits[1].dossierId").doesNotExist())
                .andExpect(jsonPath("$.visits[1].clientName").doesNotExist())
                .andExpect(jsonPath("$.visits[0].appointmentId").value(v.getId()))
                .andExpect(jsonPath("$.visits[0].clientName").value("Leïla"))
                .andExpect(jsonPath("$.requests", hasSize(1)))
                .andExpect(jsonPath("$.requests[0].dossierId").value(lead.getId()))
                .andExpect(jsonPath("$.mandate").doesNotExist());

        Annonce foreign = annonce(OTHER, "Ailleurs");
        as("AGENT", get("/api/v1/annonces/" + foreign.getId() + "/activity"))
                .andExpect(status().isNotFound());
    }
}
