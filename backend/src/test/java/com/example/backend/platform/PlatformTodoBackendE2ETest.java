package com.example.backend.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.billing.AgencyInvoiceEntity;
import com.example.backend.billing.AgencyInvoiceRepository;
import com.example.backend.billing.AgencySubscriptionEntity;
import com.example.backend.billing.AgencySubscriptionRepository;
import com.example.backend.billing.BillingPeriod;
import com.example.backend.billing.InvoiceStatus;
import com.example.backend.billing.PaymentMethod;
import com.example.backend.billing.Plan;
import com.example.backend.billing.SubscriptionService;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceReport;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.owner.OwnerAnnonceService;
import com.example.backend.repository.AnnonceReportRepository;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** SF-26, EX-PLT-013 et EX-PLT-014 : ce qui attend l'équipe Atlas, et l'état des réglages. */
@BackendE2ETest
class PlatformTodoBackendE2ETest extends BaseBackendE2ETest {

    private static final String PLATFORM = "todo-plateforme";
    private static final LocalDateTime NOW = LocalDateTime.now().withNano(0);

    @Autowired private BackendE2ETestDataBuilder data;
    @Autowired private OrganizationRepository organizations;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AnnonceReportRepository reports;
    @Autowired private AgencyRequestRepository requests;
    @Autowired private AgencySubscriptionRepository subscriptions;
    @Autowired private AgencyInvoiceRepository invoices;
    @Autowired private SubscriptionService billing;
    @PersistenceContext private EntityManager em;

    private OrganizationEntity agency(String orgId) {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(orgId);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence " + orgId);
        return organizations.saveAndFlush(o);
    }

    private void trial(String orgId, LocalDateTime end) {
        agency(orgId);
        billing.openTrial(orgId);
        AgencySubscriptionEntity s = subscriptions.findByOrgId(orgId).orElseThrow();
        s.setTrialEndsAt(end);
        subscriptions.saveAndFlush(s);
    }

    private void invoice(String orgId, PaymentMethod method, LocalDateTime issued) {
        trial(orgId, NOW.plusDays(60));
        AgencyInvoiceEntity i = new AgencyInvoiceEntity();
        i.setOrgId(orgId);
        i.setNumber("TODO-" + orgId);
        i.setStatus(InvoiceStatus.OPEN);
        i.setPlan(Plan.AGENCE);
        i.setBillingPeriod(BillingPeriod.MONTHLY);
        i.setPeriodStart(NOW);
        i.setPeriodEnd(NOW.plusMonths(1));
        i.setAmountHtCents(129_000);
        i.setTvaCents(25_800);
        i.setAmountTtcCents(154_800);
        i.setPaymentMethod(method);
        i.setIssuedAt(issued);
        i.setDueAt(issued.plusDays(7));
        i.setCustomerName("Agence");
        i.setLinesJson("[]");
        invoices.saveAndFlush(i);
    }

    private Annonce reported(String orgId, boolean owner, LocalDateTime at) {
        Annonce a =
                data.annonceBuilder()
                        .withOrgId(orgId)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        if (owner) {
            a.setPublisherKind(OwnerAnnonceService.PUBLISHER_OWNER);
            annonces.saveAndFlush(a);
        }
        AnnonceReport r = new AnnonceReport();
        r.setOrgId(orgId);
        r.setAnnonceId(a.getId());
        r.setReasonCode("REPORT_FRAUD");
        r.setStatus(AnnonceReport.STATUS_OPEN);
        r.setCreatedAt(at);
        reports.saveAndFlush(r);
        return a;
    }

    private ResultActions read(String path, String role) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                get(path).header(TENANT_HEADER, PLATFORM).with(asUser(PLATFORM, "super-1", role)));
    }

    private JsonNode todo(String role) throws Exception {
        return objectMapper.readTree(
                read("/api/v1/admin/todo", role)
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString());
    }

    private static List<String> keys(JsonNode todo) {
        List<String> out = new ArrayList<>();
        todo.get("items")
                .forEach(i -> out.add(i.get("kind").asText() + ":" + i.get("orgId").asText("")));
        return out;
    }

    @Test
    void everythingThatWaitsIsThereOldestFirst() throws Exception {
        OrganizationEntity toVerify = agency("todo-verif");
        toVerify.setVerificationStatus("PENDING");
        toVerify.setVerificationRequestedAt(NOW.minusDays(9));
        organizations.saveAndFlush(toVerify);
        requests.saveAndFlush(
                new AgencyRequestEntity(
                        "Agence Demande",
                        "Tanger",
                        "Imane",
                        "Z",
                        "i@todo.ma",
                        "+212662000222",
                        null,
                        null,
                        "ok",
                        NOW.minusDays(8)));
        reported("todo-particulier", true, NOW.minusDays(7));
        invoice("todo-virement", PaymentMethod.TRANSFER, NOW.minusDays(6));
        trial("todo-essai", NOW.plusDays(2)); // attend depuis 5 jours
        Annonce pending =
                data.annonceBuilder()
                        .withOrgId("todo-moderation")
                        .withStatus(AnnonceStatus.DRAFT)
                        .persist();
        pending.setModerationStatus(OwnerAnnonceService.MOD_PENDING);
        annonces.saveAndFlush(pending);

        JsonNode todo = todo("SUPER_ADMIN");

        assertThat(keys(todo))
                .containsSubsequence(
                        "AGENCY_VERIFICATION:todo-verif",
                        "AGENCY_REQUEST:",
                        "REPORT:todo-particulier",
                        "TRANSFER:todo-virement",
                        "TRIAL_ENDING:todo-essai",
                        "LISTING_REVIEW:todo-moderation");
        assertThat(todo.get("counts").get("TRANSFER").asInt()).isEqualTo(1);
        JsonNode transfer = todo.get("items").get(keys(todo).indexOf("TRANSFER:todo-virement"));
        assertThat(transfer.get("title").asText()).isEqualTo("Agence todo-virement");
        assertThat(transfer.get("amountCents").asLong()).isEqualTo(154_800);
        assertThat(transfer.get("reference").asText()).isEqualTo("TODO-todo-virement");
    }

    @Test
    void whatDoesNotWaitForAtlasStaysOut() throws Exception {
        trial("todo-essai-long", NOW.plusDays(8));
        trial("todo-essai-fini", NOW.minusDays(8)); // lecture seule : plus rien à rattraper ici
        invoice("todo-carte", PaymentMethod.CARD, NOW.minusDays(1));
        trial("todo-suspendue", NOW.plusDays(2));
        OrganizationEntity suspended = organizations.findByOrgId("todo-suspendue").orElseThrow();
        suspended.setSuspendedAt(NOW);
        organizations.saveAndFlush(suspended);
        reported("todo-agence-recente", false, NOW.minusDays(2));

        assertThat(keys(todo("SUPER_ADMIN"))).noneMatch(k -> k.contains("todo-"));
    }

    @Test
    void anAgencysReportComesUpWhenItDoesNotAnswer() throws Exception {
        reported("todo-agence-muette", false, NOW.minusDays(4));

        assertThat(keys(todo("MODERATOR"))).contains("REPORT:todo-agence-muette");
    }

    @Test
    void aTrialInItsGracePeriodStillCounts() throws Exception {
        trial("todo-grace", NOW.minusDays(2));

        assertThat(keys(todo("SUPER_ADMIN"))).contains("TRIAL_ENDING:todo-grace");
    }

    @Test
    void theModeratorSeesOnlyItsOwnWork() throws Exception {
        invoice("todo-virement", PaymentMethod.TRANSFER, NOW.minusDays(6));
        trial("todo-essai", NOW.plusDays(2));
        reported("todo-particulier", true, NOW.minusDays(7));

        JsonNode todo = todo("MODERATOR");

        assertThat(keys(todo)).contains("REPORT:todo-particulier");
        assertThat(keys(todo)).noneMatch(k -> k.startsWith("TRANSFER") || k.startsWith("TRIAL"));
        assertThat(todo.get("counts").has("TRANSFER")).isFalse();
        read("/api/v1/admin/todo", "ADMIN").andExpect(status().isForbidden());
    }

    @Test
    void settingsSayWhatIsMissingWithoutAnyValue() throws Exception {
        String body =
                read("/api/v1/admin/settings-status", "SUPER_ADMIN")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$[?(@.key == 'PUBLIC_URL')].ready").value(false))
                        .andExpect(jsonPath("$[?(@.key == 'DIRECTORY')].ready").value(false))
                        .andExpect(jsonPath("$[?(@.key == 'CARD')].settings").exists())
                        .andExpect(jsonPath("$[?(@.key == 'VIDEO')].ready").value(false))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(body).doesNotContain("localhost").doesNotContain("sk_");
        read("/api/v1/admin/settings-status", "MODERATOR").andExpect(status().isForbidden());
    }

    @Test
    void theAgencySheetCarriesItsRequestLimit() throws Exception {
        agency("todo-limite");
        String sheet = "/api/v1/admin/agencies/todo-limite";
        read(sheet, "SUPER_ADMIN")
                .andExpect(jsonPath("$.requestLimit.custom").isEmpty())
                .andExpect(jsonPath("$.requestLimit.standard").isNumber());

        limit("todo-limite", 240).andExpect(status().isOk());
        read(sheet, "SUPER_ADMIN").andExpect(jsonPath("$.requestLimit.custom").value(240));
        limit("todo-limite", 5).andExpect(status().isBadRequest());
        limit("inconnue", 240).andExpect(status().isNotFound());
        limit("todo-limite", null).andExpect(status().isOk());
        read(sheet, "SUPER_ADMIN").andExpect(jsonPath("$.requestLimit.custom").isEmpty());
        limit("todo-limite", null).andExpect(status().isOk());
    }

    private ResultActions limit(String orgId, Integer perMinute) throws Exception {
        em.flush();
        em.clear();
        return mockMvc.perform(
                put("/api/v1/admin/agencies/" + orgId + "/request-limit")
                        .header(TENANT_HEADER, PLATFORM)
                        .with(asUser(PLATFORM, "super-1", "SUPER_ADMIN"))
                        .contentType("application/json")
                        .content("{\"requestsPerMinute\":" + perMinute + "}"));
    }
}
