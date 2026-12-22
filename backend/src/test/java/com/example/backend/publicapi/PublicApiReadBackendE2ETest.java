package com.example.backend.publicapi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.ApiKeyRepository;
import com.example.backend.service.ApiKeyService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * SF-20, lot 3.3 (EX-API-011) : un outil tiers lit les annonces publiées et les rendez-vous de
 * l'agence de sa clé, paginés, avec un filtre par date de modification.
 */
@BackendE2ETest
class PublicApiReadBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-API-READ";
    private static final String OTHER = "ORG-API-READ-B";

    @Autowired private ApiKeyService apiKeys;
    @Autowired private ApiKeyRepository keyRepository;
    @Autowired private AnnonceRepository annonces;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    private String key;

    @BeforeEach
    void key() {
        key =
                apiKeys.createApiKey(ORG, "Site", null, ApiKeyEntity.ApiTier.FREE, "READ", null, 60)
                        .getPlainTextKey();
    }

    @AfterEach
    void cleanUp() {
        keyRepository.deleteAll(keyRepository.findByOrgId(ORG));
    }

    private Annonce annonce(String org, String title, AnnonceStatus status) {
        return testDataBuilder
                .annonceBuilder()
                .withOrgId(org)
                .withTitle(title)
                .withType(AnnonceType.SALE)
                .withPrice(new BigDecimal("1250000"))
                .withCity("Rabat")
                .withStatus(status)
                .persist();
    }

    @Test
    void onlyThePublishedListingsOfTheKeysAgency_withoutTheirPrecisePoint() throws Exception {
        Annonce published = annonce(ORG, "Appartement Agdal", AnnonceStatus.PUBLISHED);
        published.setLatitude(34.0001);
        published.setLongitude(-6.8501);
        annonces.save(published);
        annonce(ORG, "Brouillon", AnnonceStatus.DRAFT);
        annonce(ORG, "Archivée", AnnonceStatus.ARCHIVED);
        annonce(OTHER, "Autre agence", AnnonceStatus.PUBLISHED);

        mockMvc.perform(get("/api/public/v1/annonces").header("X-API-Key", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(published.getId()))
                .andExpect(jsonPath("$.content[0].title").value("Appartement Agdal"))
                .andExpect(jsonPath("$.content[0].type").value("SALE"))
                .andExpect(jsonPath("$.content[0].city").value("Rabat"))
                .andExpect(jsonPath("$.content[0].updatedAt").exists())
                .andExpect(jsonPath("$.content[0].latitude").doesNotExist())
                .andExpect(jsonPath("$.content[0].longitude").doesNotExist());

        // Rien n'a changé depuis demain.
        mockMvc.perform(
                        get("/api/public/v1/annonces")
                                .param("updatedSince", LocalDateTime.now().plusDays(1).toString())
                                .header("X-API-Key", key))
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(
                        get("/api/public/v1/annonces")
                                .param("updatedSince", "2020-01-01T00:00:00Z")
                                .header("X-API-Key", key))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void appointmentsArePagedFromTheOldestChange_andFilteredByStatus() throws Exception {
        Dossier d = testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("RDV").persist();
        LocalDateTime start = LocalDateTime.now().plusDays(2).withNano(0);
        for (int i = 0; i < 3; i++) {
            testDataBuilder
                    .appointmentBuilder()
                    .withOrgId(ORG)
                    .withDossier(d)
                    .withTimeRange(start.plusHours(i), start.plusHours(i).plusMinutes(30))
                    .withStatus(i == 2 ? AppointmentStatus.CANCELLED : AppointmentStatus.SCHEDULED)
                    .persist();
        }
        Dossier foreign =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(OTHER)
                        .withLeadName("Ailleurs")
                        .persist();
        testDataBuilder
                .appointmentBuilder()
                .withOrgId(OTHER)
                .withDossier(foreign)
                .withTimeRange(start, start.plusMinutes(30))
                .persist();

        mockMvc.perform(
                        get("/api/public/v1/appointments")
                                .param("size", "2")
                                .header("X-API-Key", key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.content[0].dossierId").value(d.getId()));
        mockMvc.perform(
                        get("/api/public/v1/appointments")
                                .param("size", "2")
                                .param("page", "1")
                                .header("X-API-Key", key))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.hasNext").value(false));
        mockMvc.perform(
                        get("/api/public/v1/appointments")
                                .param("status", "cancelled")
                                .header("X-API-Key", key))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("CANCELLED"));
    }

    @Test
    void wrongParametersAre400() throws Exception {
        mockMvc.perform(
                        get("/api/public/v1/appointments")
                                .param("size", "101")
                                .header("X-API-Key", key))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        get("/api/public/v1/annonces")
                                .param("updatedSince", "hier")
                                .header("X-API-Key", key))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        get("/api/public/v1/appointments")
                                .param("status", "PERDU")
                                .header("X-API-Key", key))
                .andExpect(status().isBadRequest());
    }
}
