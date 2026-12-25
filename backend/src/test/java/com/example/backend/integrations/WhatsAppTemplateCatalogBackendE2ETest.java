package com.example.backend.integrations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.WhatsAppTemplate;
import com.example.backend.entity.enums.TemplateCategory;
import com.example.backend.entity.enums.TemplateStatus;
import com.example.backend.repository.WhatsAppTemplateRepository;
import com.example.backend.service.WhatsAppTemplateValidationService;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Modèles WhatsApp fournis par Atlas : préparés en brouillon, jamais envoyés à Meta d'office. */
@BackendE2ETest
class WhatsAppTemplateCatalogBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "WA-CATALOGUE";
    private static final String VISIT = "visit_booking_confirmation";
    private static final String CLOSING = "closing_condition_reminder";

    @Autowired private WhatsAppTemplateRepository templates;
    @Autowired private WhatsAppTemplateValidationService validation;
    @Autowired private EntityManager entityManager;

    private ResultActions prepare(String org, String role, String name) throws Exception {
        ResultActions r =
                mockMvc.perform(
                        post("/api/whatsapp/templates/prepare")
                                .header("X-Org-Id", org)
                                .with(asUser(org, "u-" + role.toLowerCase(), role))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"" + name + "\"}"));
        entityManager.flush();
        entityManager.clear();
        return r;
    }

    private List<WhatsAppTemplate> of(String org) {
        return templates.findAllByOrgId(org);
    }

    @Test
    void everyTextIsAcceptableToMeta() {
        for (WhatsAppTemplateCatalog.Entry e : WhatsAppTemplateCatalog.ENTRIES) {
            validation.validateTemplateFormat(e.draft("https://atlas.test"));
            assertThat(Pattern.compile("\\{\\{\\d+}}").matcher(e.text()).results().count())
                    .as(e.name() + " " + e.language())
                    .isEqualTo(e.examples().size());
            assertThat(e.text()).doesNotStartWith("{{").doesNotMatch("(?s).*}}[\\s\\p{Punct}]*$");
        }
    }

    @Test
    void theAdminPreparesEveryLanguageAsADraft_onlyOnce() throws Exception {
        prepare(ORG, "ADMIN", VISIT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].status").value("DRAFT"))
                .andExpect(jsonPath("$[0].language").value("fr"))
                .andExpect(jsonPath("$[1].language").value("ar"));
        prepare(ORG, "ADMIN", VISIT).andExpect(status().isOk());

        assertThat(of(ORG))
                .hasSize(2)
                .allSatisfy(
                        t -> {
                            assertThat(t.getStatus()).isEqualTo(TemplateStatus.DRAFT);
                            assertThat(t.getMetaSubmissionId()).isNull();
                            assertThat(t.getComponents().toString()).contains("/visite/exemple");
                        });
    }

    @Test
    void anExistingTemplateIsNeverTouched() throws Exception {
        WhatsAppTemplate mine = new WhatsAppTemplate();
        mine.setOrgId(ORG);
        mine.setName(VISIT);
        mine.setLanguage("fr");
        mine.setCategory(TemplateCategory.UTILITY);
        mine.setStatus(TemplateStatus.APPROVED);
        mine.setDescription("Le mien");
        mine.setCurrentVersion(1);
        Long id = templates.save(mine).getId();

        prepare(ORG, "ADMIN", VISIT).andExpect(status().isOk());

        WhatsAppTemplate after = templates.findById(id).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(TemplateStatus.APPROVED);
        assertThat(after.getDescription()).isEqualTo("Le mien");
        assertThat(of(ORG)).extracting(WhatsAppTemplate::getLanguage).containsOnlyOnce("fr", "ar");
    }

    @Test
    void onlyTheAdminPrepares_andOnlyKnownTemplates() throws Exception {
        for (String role : List.of("MANAGER", "AGENT")) {
            prepare(ORG, role, CLOSING).andExpect(status().isForbidden());
        }
        prepare(ORG, "ADMIN", "inconnu").andExpect(status().isBadRequest());
        assertThat(of(ORG)).isEmpty();
    }

    @Test
    void eachAgencyHasItsOwnDrafts() throws Exception {
        prepare(ORG, "ADMIN", CLOSING).andExpect(status().isOk());
        prepare("WA-CATALOGUE-B", "ADMIN", CLOSING).andExpect(status().isOk());
        assertThat(of(ORG)).hasSize(1);
        assertThat(of("WA-CATALOGUE-B")).hasSize(1);
    }

    /** Un modèle arabe absent ne doit pas être caché par le français approuvé. */
    @Test
    void theIntegrationsScreenGivesOneStatePerLanguage() throws Exception {
        prepare(ORG, "ADMIN", CLOSING);
        String path = "$.whatsapp.templates[?(@.name=='%s' && @.language=='%s')].%s";
        mockMvc.perform(
                        get("/api/v1/integrations")
                                .header("X-Org-Id", ORG)
                                .with(asUser(ORG, "u-admin", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath(path, CLOSING, "fr", "status").value("DRAFT"))
                .andExpect(
                        jsonPath(path, CLOSING, "fr", "id")
                                .value(of(ORG).get(0).getId().intValue()))
                .andExpect(jsonPath(path, VISIT, "ar", "status").value("MISSING"));
    }
}
