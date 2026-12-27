package com.example.backend.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.people.ContactRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.MessageRepository;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * SF-03, décisions d'Adel du 2026-12-27 : messages reliés à la personne (D3), consentement sur le
 * lead (D2), clés du mandat et de l'annonce (D1), archivage d'un contact (D8).
 */
@BackendE2ETest
class PersonLinksBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-PERSON-LINKS";

    @Autowired private EntityManager em;
    @Autowired private MessageRepository messages;
    @Autowired private ContactRepository contacts;
    @Autowired private AnnonceRepository annonces;
    @Autowired private JdbcTemplate jdbc;

    private RequestPostProcessor admin;

    @BeforeEach
    void users() {
        admin = asUser(ORG, "admin-links", "ADMIN");
    }

    @Test
    void messages_followTheDossiersPerson() throws Exception {
        long id = create("0612000001");
        long before = message(id, "Bonjour, l'appartement est-il libre ?");
        // Le lead n'a pas encore de contact : le message n'a personne.
        assertThat(contactOf(before)).isNull();

        move(id, "CRM_QUALIFIED");
        long person = personOf(id);
        assertThat(person).isPositive();
        // La conversion rattrape les messages écrits avant.
        assertThat(contactOf(before)).isEqualTo(person);
        // Un nouveau message est relié tout de suite.
        assertThat(contactOf(message(id, "Oui, samedi me va."))).isEqualTo(person);
    }

    @Test
    void choosingAKnownPerson_movesTheMessagesAndDropsTheUnusedCard() throws Exception {
        long first = create("0612000011");
        move(first, "CRM_QUALIFIED");
        long known = personOf(first);

        long second = create("0612000011");
        move(second, "CRM_QUALIFIED");
        long created = personOf(second);
        assertThat(created).isNotEqualTo(known);
        long msg = message(second, "Je reviens vers vous.");
        assertThat(contactOf(msg)).isEqualTo(created);

        call(
                        json(
                                put("/api/v1/dossiers/" + second + "/deal/contact"),
                                Map.of("contactId", known)),
                        admin)
                .andExpect(status().isOk());
        assertThat(contactOf(msg)).isEqualTo(known);
        // La fiche créée en double n'est plus citée par rien, même pas par un message.
        assertThat(contacts.findById(created)).isEmpty();
    }

    @Test
    void consent_mayBeKeptOnTheLeadAlone() throws Exception {
        long id = create("0612000021");
        long lead = dossier(id).getLeadId();
        jdbc.update(
                "INSERT INTO consentement (org_id, lead_id, consent_type, channel, status)"
                        + " VALUES (?, ?, 'TRANSACTIONNEL', 'WHATSAPP', 'PENDING')",
                ORG,
                lead);
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "INSERT INTO consentement (org_id, consent_type, channel,"
                                                + " status) VALUES (?, 'TRANSACTIONNEL',"
                                                + " 'WHATSAPP', 'PENDING')",
                                        ORG))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void links_toAMandateOrAProperty_mustExist() {
        Annonce annonce = new Annonce();
        annonce.setOrgId(ORG);
        annonce.setTitle("Appartement Maârif");
        annonce.setStatus(AnnonceStatus.DRAFT);
        annonce.setType(AnnonceType.SALE);
        annonce.setPrice(BigDecimal.valueOf(1_200_000));
        annonce.setCurrency("MAD");
        long id = annonces.save(annonce).getId();

        // Le lien reste facultatif.
        assertThat(jdbc.update("UPDATE annonce SET mandate_id = NULL WHERE id = ?", id))
                .isEqualTo(1);
        // Le mandat cite un bien obligatoire : sa clé est posée.
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE"
                                        + " LOWER(CONSTRAINT_NAME) = 'fk_mandate_property'",
                                Integer.class))
                .isEqualTo(1);
        // Dernière instruction : PostgreSQL annule la transaction du test après une erreur.
        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE annonce SET mandate_id = 987654321 WHERE id = ?",
                                        id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** D4 : sur PostgreSQL, la base refuse aussi plus de 100 % de parts en cours (V247). */
    @Test
    void currentShares_overAHundredPercent_areRefusedByPostgres() throws Exception {
        String product =
                jdbc.execute(
                        (org.springframework.jdbc.core.ConnectionCallback<String>)
                                c -> c.getMetaData().getDatabaseProductName());
        assumeTrue("PostgreSQL".equalsIgnoreCase(product), "Déclencheur PostgreSQL seulement");
        Long property =
                jdbc.queryForObject(
                        "INSERT INTO property (entered_by_org_id, title, transaction_type, city,"
                                + " verification_status, created_at, updated_at) VALUES (?, 'Villa',"
                                + " 'SALE', 'Casablanca', 'NONE', NOW(), NOW()) RETURNING id",
                        Long.class,
                        ORG);
        String share =
                "INSERT INTO bien_proprietaire (property_id, share_percent, started_on, created_at)"
                        + " VALUES (?, ?, CURRENT_DATE, NOW())";
        jdbc.update(share, property, new BigDecimal("60"));
        // Une part terminée ne compte plus.
        jdbc.update(
                "UPDATE bien_proprietaire SET ended_on = CURRENT_DATE WHERE property_id = ?",
                property);
        jdbc.update(share, property, new BigDecimal("50"));
        // Dernière instruction : PostgreSQL annule la transaction du test après une erreur.
        assertThatThrownBy(() -> jdbc.update(share, property, new BigDecimal("60")))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("100");
    }

    @Test
    void archivedContact_leavesTheList_andComesBack() throws Exception {
        long id = create("0612000031");
        move(id, "CRM_QUALIFIED");
        long contact = personOf(id);

        call(post("/api/v1/contacts/" + contact + "/archive"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").isNotEmpty());
        call(get("/api/v1/contacts").param("q", "0612000031"), admin)
                .andExpect(jsonPath("$.totalElements").value(0));
        call(get("/api/v1/contacts").param("archived", "true"), admin)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(contact));
        // La fiche reste lisible pour pouvoir le désarchiver ; on ne la modifie pas archivée.
        call(get("/api/v1/contacts/" + contact), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contact.archivedAt").isNotEmpty());
        call(json(patch("/api/v1/contacts/" + contact), Map.of("displayName", "Samira A.")), admin)
                .andExpect(status().isNotFound());

        call(post("/api/v1/contacts/" + contact + "/restore"), admin)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archivedAt").isEmpty());
        call(get("/api/v1/contacts").param("q", "0612000031"), admin)
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    private long personOf(long dossierId) throws Exception {
        return json(call(get("/api/v1/dossiers/" + dossierId + "/deal"), admin))
                .at("/contact/id")
                .asLong();
    }

    private Long contactOf(long messageId) {
        fresh();
        return messages.findById(messageId).orElseThrow().getContactId();
    }

    private long message(long dossierId, String text) throws Exception {
        ResultActions created =
                call(
                                json(
                                        post("/api/v1/messages"),
                                        Map.of(
                                                "dossierId",
                                                dossierId,
                                                "channel",
                                                "WHATSAPP",
                                                "direction",
                                                "INBOUND",
                                                "content",
                                                text,
                                                "timestamp",
                                                "2026-12-27T10:00:00")),
                                admin)
                        .andExpect(status().isCreated());
        return json(created).get("id").asLong();
    }

    private long create(String phone) throws Exception {
        ResultActions created =
                call(
                                json(
                                        post("/api/v1/dossiers"),
                                        Map.of(
                                                "leadName",
                                                "Samira Alami",
                                                "leadPhone",
                                                phone,
                                                "caseType",
                                                "CRM_LEAD_BUY")),
                                admin)
                        .andExpect(status().isCreated());
        return json(created).get("id").asLong();
    }

    private void move(long id, String code) throws Exception {
        call(json(patch("/api/v1/dossiers/" + id + "/status"), Map.of("statusCode", code)), admin)
                .andExpect(status().isOk());
    }

    private Dossier dossier(long id) {
        fresh();
        return em.find(Dossier.class, id);
    }

    private void fresh() {
        em.flush();
        em.clear();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, Object body)
            throws Exception {
        return b.contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body));
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private ResultActions call(MockHttpServletRequestBuilder b, RequestPostProcessor user)
            throws Exception {
        fresh();
        return mockMvc.perform(b.header(TENANT_HEADER, ORG).with(user));
    }
}
