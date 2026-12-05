package com.example.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.support.AgencyStates;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Fiche d'action (lot T2) : modèles de messages WhatsApp ({@code /api/whatsapp/templates}). Cycle
 * de vie : brouillon → soumis à WhatsApp → approuvé (par Meta, ou saisi par la plateforme) → actif,
 * pause, désactivé. Sans identifiants Meta, rien n'est approuvé. Pas de module dédié ; pas de lien
 * à un dossier (pas de cas « mes dossiers »).
 */
@BackendE2ETest
class WhatsAppTemplateBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "WA-TPL-A";
    private static final String OTHER = "WA-TPL-B";

    @Autowired private WhatsAppTemplateRepository templates;
    @Autowired private AgencyStates agencies;
    @PersistenceContext private EntityManager entityManager;

    private static String template(String name, String text) {
        return "{\"name\":\""
                + name
                + "\",\"language\":\"fr\",\"category\":\"UTILITY\",\"description\":\"Rappel\","
                + "\"components\":[{\"type\":\"BODY\",\"text\":\""
                + text
                + "\"}]}";
    }

    private ResultActions as(MockHttpServletRequestBuilder b, String org, String role)
            throws Exception {
        return mockMvc.perform(
                b.header("X-Org-Id", org)
                        .with(asUser(org, "tpl-" + role.toLowerCase(), role))
                        .contentType(MediaType.APPLICATION_JSON));
    }

    private ResultActions admin(MockHttpServletRequestBuilder b) throws Exception {
        return as(b, ORG, "ADMIN");
    }

    private long draft(String name) throws Exception {
        String body =
                admin(post("/api/whatsapp/templates").content(template(name, "Bonjour {{1}}")))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("DRAFT"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private TemplateStatus statusOf(long id) {
        entityManager.flush();
        entityManager.clear();
        return templates.findById(id).orElseThrow().getStatus();
    }

    /** Brouillon soumis puis approuvé par la plateforme (comme le ferait Meta). */
    private long approved(String name) throws Exception {
        long id = draft(name);
        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval"))
                .andExpect(status().isOk());
        as(
                        post("/api/whatsapp/templates/" + id + "/approve")
                                .content("{\"whatsAppTemplateId\":\"meta-" + name + "\"}"),
                        ORG,
                        "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        return id;
    }

    @Test
    void fullLifecycle_fromDraftToDeletion() throws Exception {
        long id = approved("rappel_visite");
        admin(post("/api/whatsapp/templates/" + id + "/activate")).andExpect(status().isOk());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.ACTIVE);

        admin(delete("/api/whatsapp/templates/" + id)).andExpect(status().isBadRequest());
        assertThat(templates.findById(id)).as("un modèle actif n'est pas supprimé").isPresent();

        admin(post("/api/whatsapp/templates/" + id + "/pause")).andExpect(status().isOk());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.PAUSED);
        admin(post("/api/whatsapp/templates/" + id + "/activate")).andExpect(status().isOk());
        admin(post("/api/whatsapp/templates/" + id + "/deactivate")).andExpect(status().isOk());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.INACTIVE);

        admin(delete("/api/whatsapp/templates/" + id)).andExpect(status().isNoContent());
        assertThat(templates.findById(id)).isEmpty();
    }

    @Test
    void aTemplateNotApprovedByWhatsAppCannotBeActivated() throws Exception {
        long id = draft("brouillon_seul");
        admin(post("/api/whatsapp/templates/" + id + "/activate"))
                .andExpect(status().isBadRequest())
                .andExpect(
                        jsonPath("$.detail")
                                .value(org.hamcrest.Matchers.containsString("approuvé")));
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.DRAFT);

        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval"))
                .andExpect(status().isOk());
        admin(post("/api/whatsapp/templates/" + id + "/activate"))
                .andExpect(status().isBadRequest());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.PENDING);
    }

    @Test
    void withoutMetaCredentials_pollingNeverInventsAnApproval() throws Exception {
        long id = draft("sans_meta");
        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval"))
                .andExpect(status().isOk());
        admin(post("/api/whatsapp/templates/" + id + "/poll-status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(templates.findById(id).orElseThrow().getWhatsAppTemplateId()).isNull();
    }

    @Test
    void onlyThePlatformRecordsMetasDecision() throws Exception {
        long id = draft("decision_meta");
        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval"))
                .andExpect(status().isOk());
        admin(
                        post("/api/whatsapp/templates/" + id + "/approve")
                                .content("{\"whatsAppTemplateId\":\"x\"}"))
                .andExpect(status().isForbidden());
        admin(
                        post("/api/whatsapp/templates/" + id + "/reject")
                                .content("{\"rejectionReason\":\"x\"}"))
                .andExpect(status().isForbidden());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.PENDING);

        as(
                        post("/api/whatsapp/templates/" + id + "/reject")
                                .content("{\"rejectionReason\":\"Contenu promotionnel\"}"),
                        ORG,
                        "SUPER_ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        // Un modèle refusé ne se réapprouve pas sans nouvelle soumission.
        as(
                        post("/api/whatsapp/templates/" + id + "/approve")
                                .content("{\"whatsAppTemplateId\":\"x\"}"),
                        ORG,
                        "SUPER_ADMIN")
                .andExpect(status().isBadRequest());
    }

    @Test
    void agencyMembersCannotPostMetasStatusEvents() throws Exception {
        long id = draft("evenement_meta");
        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval")).andExpect(status().isOk());
        for (String role : new String[] {"AGENT", "ADMIN"}) {
            as(post("/api/v1/whatsapp/webhooks/template-status").content("{\"entry\":[]}"), ORG, role)
                    .andExpect(status().isForbidden());
        }
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.PENDING);
    }

    @Test
    void approvedTextIsNotChangedInPlace_butItsDescriptionIs() throws Exception {
        long id = approved("texte_fige");
        admin(
                        put("/api/whatsapp/templates/" + id)
                                .content(template("texte_fige", "Autre texte {{1}}")))
                .andExpect(status().isBadRequest());
        assertThat(templates.findById(id).orElseThrow().getComponents().toString())
                .contains("Bonjour");

        String sameTextNewDescription =
                template("texte_fige", "Bonjour {{1}}")
                        .replace("\"Rappel\"", "\"Rappel de visite\"");
        admin(put("/api/whatsapp/templates/" + id).content(sameTextNewDescription))
                .andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        assertThat(templates.findById(id).orElseThrow().getDescription())
                .isEqualTo("Rappel de visite");
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.APPROVED);
    }

    @Test
    void draftIsEditable_andInvalidNamesAreRefused() throws Exception {
        long id = draft("modifiable");
        admin(put("/api/whatsapp/templates/" + id).content(template("modifiable", "Nouveau {{1}}")))
                .andExpect(status().isOk());

        long before = templates.count();
        admin(post("/api/whatsapp/templates").content(template("Nom Avec Espaces", "x")))
                .andExpect(status().isBadRequest());
        admin(post("/api/whatsapp/templates").content("{\"language\":\"fr\"}"))
                .andExpect(status().isBadRequest());
        assertThat(templates.count()).isEqualTo(before);
    }

    @Test
    void agentsAndManagersDoNotManageTemplates() throws Exception {
        long id = draft("reserve_admin");
        for (String role : new String[] {"AGENT", "MANAGER"}) {
            as(
                            post("/api/whatsapp/templates")
                                    .content(template("autre_" + role.toLowerCase(), "x")),
                            ORG,
                            role)
                    .andExpect(status().isForbidden());
            as(post("/api/whatsapp/templates/" + id + "/submit-for-approval"), ORG, role)
                    .andExpect(status().isForbidden());
            as(delete("/api/whatsapp/templates/" + id), ORG, role)
                    .andExpect(status().isForbidden());
        }
        assertThat(templates.findById(id)).isPresent();
    }

    @Test
    void anotherAgencyNeitherSeesNorChangesTheTemplate() throws Exception {
        long id = draft("prive_agence");
        entityManager.flush();
        entityManager.clear();
        as(get("/api/whatsapp/templates/" + id), OTHER, "ADMIN").andExpect(status().isNotFound());
        as(
                        put("/api/whatsapp/templates/" + id)
                                .content(template("prive_agence", "pirate")),
                        OTHER,
                        "ADMIN")
                .andExpect(status().isNotFound());
        as(post("/api/whatsapp/templates/" + id + "/submit-for-approval"), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        as(delete("/api/whatsapp/templates/" + id), OTHER, "ADMIN")
                .andExpect(status().isNotFound());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.DRAFT);
    }

    @Test
    void readOnlyAgencyKeepsReadingButCannotWrite() throws Exception {
        long id = draft("lecture_seule");
        agencies.readOnly(ORG);
        admin(post("/api/whatsapp/templates/" + id + "/submit-for-approval"))
                .andExpect(status().isPaymentRequired());
        admin(get("/api/whatsapp/templates/" + id)).andExpect(status().isOk());
        assertThat(statusOf(id)).isEqualTo(TemplateStatus.DRAFT);
    }
}
