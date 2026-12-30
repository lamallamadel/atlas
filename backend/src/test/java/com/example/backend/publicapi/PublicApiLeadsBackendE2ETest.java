package com.example.backend.publicapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.ActivityEntity;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.repository.ActivityRepository;
import com.example.backend.repository.ApiKeyRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.service.ApiKeyService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-20, lot 3.2 : un outil tiers crée des leads (EX-API-007 à 009), ajoute des notes (EX-API-010)
 * et cherche un dossier par téléphone ou e-mail, avec la clé de l'agence.
 */
@BackendE2ETest
class PublicApiLeadsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-API-LEADS";
    private static final String OTHER = "ORG-API-LEADS-B";
    private static final String LEADS = "/api/public/v1/leads";

    @Autowired private ApiKeyService apiKeys;
    @Autowired private ApiKeyRepository keyRepository;
    @Autowired private DossierRepository dossiers;
    @Autowired private ActivityRepository activities;
    @Autowired private ConsentementRepository consents;
    @Autowired private AgencyStates agencyStates;
    @Autowired private ApiIdempotencyRepository idempotency;
    @Autowired private ApiIdempotencyPurge purge;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;

    private String writeKey;
    private String readKey;
    private String otherKey;

    @BeforeEach
    void keys() {
        writeKey = key(ORG, "Zapier", "READ,WRITE");
        readKey = key(ORG, "Tableau de bord", "READ");
        otherKey = key(OTHER, "Autre agence", "READ,WRITE");
    }

    @AfterEach
    void cleanUp() {
        idempotency.deleteAll();
        for (String org : new String[] {ORG, OTHER}) {
            keyRepository.deleteAll(keyRepository.findByOrgId(org));
        }
    }

    private String key(String org, String name, String scopes) {
        return apiKeys.createApiKey(org, name, null, ApiKeyEntity.ApiTier.FREE, scopes, null, 60)
                .getPlainTextKey();
    }

    private ResultActions lead(String key, String json, String idempotencyKey) throws Exception {
        var req =
                post(LEADS)
                        .header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json);
        if (idempotencyKey != null) {
            req = req.header("Idempotency-Key", idempotencyKey);
        }
        return mockMvc.perform(req);
    }

    private long dossierId(ResultActions result) throws Exception {
        JsonNode body =
                objectMapper.readTree(
                        result.andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8));
        return body.get("dossierId").asLong();
    }

    private List<ActivityEntity> history(long dossierId) {
        return activities
                .findByDossierIdOrderByCreatedAtDesc(dossierId, PageRequest.of(0, 50))
                .getContent();
    }

    @Test
    void aWriteKeyCreatesANewDossierInItsAgency_withTheCallersSource() throws Exception {
        long id =
                dossierId(
                        lead(
                                        writeKey,
                                        "{\"name\":\"Salma Idrissi\",\"phone\":\"+212611000001\","
                                                + "\"email\":\"salma@exemple.ma\","
                                                + "\"source\":\"Facebook\","
                                                + "\"message\":\"Cherche un 3 pièces à Rabat\"}",
                                        null)
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.created").value(true)));

        Dossier d = dossiers.findById(id).orElseThrow();
        assertThat(d.getOrgId()).isEqualTo(ORG);
        assertThat(d.getStatus()).isEqualTo(DossierStatus.NEW);
        assertThat(d.getLeadName()).isEqualTo("Salma Idrissi");
        assertThat(d.getLeadEmail()).isEqualTo("salma@exemple.ma");
        assertThat(d.getLeadSource()).isEqualTo("Facebook");
        // R-API-04 : l'historique porte le nom de la clé.
        assertThat(history(id))
                .anySatisfy(
                        a -> {
                            assertThat(a.getContent())
                                    .contains("Lead reçu par l'API")
                                    .contains("Cherche un 3 pièces à Rabat");
                            assertThat(a.getCreatedBy()).isEqualTo("Clé d'API « Zapier »");
                        });
        mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                                        "/api/v1/activities")
                                .param("dossierId", String.valueOf(id))
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "admin-api", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath(
                                "$.content[*].createdByName",
                                org.hamcrest.Matchers.hasItem("Clé d'API « Zapier »")));
        // R-API-05 : sans consentement envoyé, aucun n'est enregistré.
        assertThat(consents.findByDossierId(id)).isEmpty();

        // Sans source, « API ».
        long plain =
                dossierId(
                        lead(writeKey, "{\"name\":\"Omar\",\"email\":\"omar@exemple.ma\"}", null)
                                .andExpect(status().isCreated()));
        assertThat(dossiers.findById(plain).orElseThrow().getLeadSource()).isEqualTo("API");
    }

    @Test
    void aConsentIsRecordedOnlyWithItsProof() throws Exception {
        lead(
                        writeKey,
                        "{\"name\":\"Sans preuve\",\"phone\":\"+212611000002\","
                                + "\"consent\":{\"marketing\":true}}",
                        null)
                .andExpect(status().isBadRequest());

        long id =
                dossierId(
                        lead(
                                        writeKey,
                                        "{\"name\":\"Avec preuve\",\"phone\":\"+212611000003\","
                                                + "\"consent\":{\"text\":\"J'accepte d'être"
                                                + " recontacté\","
                                                + "\"grantedAt\":\"2026-12-20T09:00:00Z\","
                                                + "\"marketing\":true}}",
                                        null)
                                .andExpect(status().isCreated()));
        List<ConsentementEntity> granted = consents.findByDossierId(id);
        // Téléphone et WhatsApp, pour le suivi et pour la prospection.
        assertThat(granted).hasSize(4);
        assertThat(granted)
                .extracting(ConsentementEntity::getConsentType)
                .containsOnly(ConsentementType.TRANSACTIONNEL, ConsentementType.MARKETING);
        assertThat(granted.get(0).getMeta())
                .containsEntry("consentText", "J'accepte d'être recontacté")
                .containsEntry("grantedAt", "2026-12-20T09:00:00Z")
                .containsEntry("apiKey", "Zapier");
    }

    @Test
    void aKnownPhoneOfAnOpenDossier_isAddedToIt_withoutADuplicate() throws Exception {
        Dossier open =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Client connu")
                        .withLeadPhone("+212611111111")
                        .persist();
        long before = dossiers.count();

        // CA-API-003
        lead(
                        writeKey,
                        "{\"name\":\"Client connu\",\"phone\":\"+212611111111\","
                                + "\"message\":\"Toujours intéressé\"}",
                        null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false))
                .andExpect(jsonPath("$.dossierId").value(open.getId()));
        assertThat(dossiers.count()).isEqualTo(before);
        assertThat(history(open.getId()))
                .anySatisfy(a -> assertThat(a.getContent()).contains("Toujours intéressé"));

        // Le même numéro dans une autre agence n'y est pas rattaché.
        lead(otherKey, "{\"name\":\"Client connu\",\"phone\":\"+212611111111\"}", null)
                .andExpect(status().isCreated());
    }

    @Test
    void theSameIdempotencyKeyCreatesOneDossier_andAnotherContentIsRefused() throws Exception {
        String body = "{\"name\":\"Idem\",\"phone\":\"+212611000004\"}";
        long first =
                dossierId(lead(writeKey, body, "form-42").andExpect(status().isCreated()));
        long before = dossiers.count();

        // CA-API-002 : rejouée, la même réponse, aucun dossier de plus.
        long again =
                dossierId(
                        lead(writeKey, body, "form-42")
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.created").value(true)));
        assertThat(again).isEqualTo(first);
        assertThat(dossiers.count()).isEqualTo(before);

        lead(writeKey, "{\"name\":\"Autre\",\"phone\":\"+212611000005\"}", "form-42")
                .andExpect(status().isConflict());
        // La même clé d'idempotence dans une autre agence ne se mélange pas.
        lead(otherKey, body, "form-42").andExpect(status().isCreated());
    }

    @Test
    void anIdempotencyKeyOlderThan24Hours_isPurged_andCanServeAgain() throws Exception {
        Long keyId = keyRepository.findByOrgId(ORG).get(0).getId();
        idempotency.save(
                new ApiIdempotency(
                        ORG, keyId, "vieille", "0".repeat(64), LocalDateTime.now().minusHours(25)));
        idempotency.save(
                new ApiIdempotency(ORG, keyId, "récente", "1".repeat(64), LocalDateTime.now()));
        assertThat(purge.purge()).isEqualTo(1);
        assertThat(idempotency.findByOrgIdAndIdempotencyKey(ORG, "vieille")).isEmpty();
        assertThat(idempotency.findByOrgIdAndIdempotencyKey(ORG, "récente")).isPresent();
    }

    @Test
    void aReadKeyCannotCreate_andMissingFieldsAre400() throws Exception {
        long before = dossiers.count();
        // CA-API-006
        lead(readKey, "{\"name\":\"Refusé\",\"phone\":\"+212611000006\"}", null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("API_SCOPE_REQUIRED"));
        lead(writeKey, "{\"phone\":\"+212611000007\"}", null).andExpect(status().isBadRequest());
        lead(writeKey, "{\"name\":\"Sans contact\"}", null).andExpect(status().isBadRequest());
        lead(writeKey, "{\"name\":\"X\",\"phone\":\"+2126\",\"annonceId\":999999999}", null)
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post(LEADS)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Sans clé\",\"phone\":\"+212611000008\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(dossiers.count()).isEqualTo(before);
    }

    @Test
    void aReadOnlyAgencyOrAModuleOff_createsNothing() throws Exception {
        long before = dossiers.count();
        agencyStates.readOnly(ORG);
        lead(writeKey, "{\"name\":\"Lecture seule\",\"phone\":\"+212611000009\"}", null)
                .andExpect(status().isPaymentRequired());
        agencyStates.active(ORG);
        agencyStates.moduleOff(ORG, Feature.ADDON_PUBLIC_API);
        lead(writeKey, "{\"name\":\"Module coupé\",\"phone\":\"+212611000010\"}", null)
                .andExpect(status().isForbidden());
        agencyStates.moduleOn(ORG, Feature.ADDON_PUBLIC_API);
        assertThat(dossiers.count()).isEqualTo(before);
    }

    @Test
    void aNoteIsSignedWithTheKeyName_andAnotherAgencysDossierIs404() throws Exception {
        Dossier d =
                testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("Noté").persist();
        Dossier foreign =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(OTHER)
                        .withLeadName("Ailleurs")
                        .persist();

        mockMvc.perform(
                        post("/api/public/v1/dossiers/" + d.getId() + "/notes")
                                .header("X-API-Key", writeKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\"Rappel demandé via le formulaire\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author").value("Clé d'API « Zapier »"));
        assertThat(history(d.getId()))
                .anySatisfy(
                        a -> {
                            assertThat(a.getContent())
                                    .isEqualTo("Rappel demandé via le formulaire");
                            assertThat(a.getCreatedBy()).isEqualTo("Clé d'API « Zapier »");
                        });

        mockMvc.perform(
                        post("/api/public/v1/dossiers/" + foreign.getId() + "/notes")
                                .header("X-API-Key", writeKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\"Intrusion\"}"))
                .andExpect(status().isNotFound());
        assertThat(history(foreign.getId())).isEmpty();

        mockMvc.perform(
                        post("/api/public/v1/dossiers/" + d.getId() + "/notes")
                                .header("X-API-Key", readKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"text\":\"Lecture seule\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aReadKeyFindsOpenDossiersByPhoneOrEmail_ofItsAgencyOnly() throws Exception {
        Dossier mine =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Cherché")
                        .withLeadPhone("+212622222222")
                        .persist();
        testDataBuilder
                .dossierBuilder()
                .withOrgId(OTHER)
                .withLeadName("Même numéro ailleurs")
                .withLeadPhone("+212622222222")
                .persist();

        mockMvc.perform(
                        get("/api/public/v1/dossiers/search")
                                .param("phone", "+212622222222")
                                .header("X-API-Key", readKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(mine.getId()));
        mockMvc.perform(get("/api/public/v1/dossiers/search").header("X-API-Key", readKey))
                .andExpect(status().isBadRequest());
    }
}
