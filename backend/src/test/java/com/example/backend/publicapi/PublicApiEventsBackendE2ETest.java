package com.example.backend.publicapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.ApiKeyEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.WebhookDeliveryEntity;
import com.example.backend.entity.WebhookSubscriptionEntity;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.mandate.AgencyAlert;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.WebhookDeliveryRepository;
import com.example.backend.repository.WebhookSubscriptionRepository;
import com.example.backend.service.ApiKeyService;
import com.example.backend.service.WebhookRetryWorker;
import com.example.backend.service.WebhookService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * SF-20, lot 3.4 : les événements partent vraiment après le commit vers les abonnements de
 * l'agence (EX-API-012, CA-API-004), un outil s'abonne et se désabonne avec sa clé (EX-API-013), et
 * 50 échecs de suite mettent l'abonnement en pause (R-API-07).
 */
@BackendE2ETest
@RecordApplicationEvents
class PublicApiEventsBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "API-EVT";
    private static final String OTHER = "API-EVT-B";
    /** {@code .invalid} ne se résout jamais : la livraison est refusée sans sortir du poste. */
    private static final String TARGET = "https://hooks.atlas-test.invalid/zap";

    @Autowired private ApiKeyService apiKeys;
    @Autowired private WebhookService webhookService;
    @Autowired private WebhookSubscriptionRepository subscriptions;
    @Autowired private WebhookDeliveryRepository deliveries;
    @Autowired private DossierRepository dossiers;
    @Autowired private WebhookRetryWorker worker;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private ApplicationEvents events;

    @AfterEach
    void deleteTheTestAgencies() {
        List<String> tables =
                jdbc.queryForList(
                        "SELECT LOWER(table_name) FROM information_schema.columns WHERE"
                                + " LOWER(column_name) = 'org_id' AND LOWER(table_schema) IN"
                                + " ('public')",
                        String.class);
        for (int pass = 0; pass < 6; pass++) {
            boolean blocked = false;
            for (String table : tables) {
                try {
                    jdbc.update(
                            "DELETE FROM " + table + " WHERE org_id IN (?, ?)", ORG, OTHER);
                } catch (DataAccessException fkStillReferenced) {
                    blocked = true;
                }
            }
            if (!blocked) {
                return;
            }
        }
    }

    private String key(String org) {
        return apiKeys.createApiKey(
                        org, "Zapier", null, ApiKeyEntity.ApiTier.FREE, "READ", null, 60)
                .getPlainTextKey();
    }

    private Dossier dossier(String name) {
        Dossier d = new Dossier();
        d.setOrgId(ORG);
        d.setCaseType("CRM_LEAD_BUY");
        d.setStatusCode("CRM_NEW");
        d.setStatus(DossierStatus.NEW);
        d.setLeadName(name);
        d.setLeadPhone("+212670009911");
        d.setLeadSource("Facebook");
        return d;
    }

    private List<WebhookDeliveryEntity> deliveriesOf(Long subscriptionId) {
        return deliveries.findAll().stream()
                .filter(x -> subscriptionId.equals(x.getSubscriptionId()))
                .toList();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void aSubscribedToolReceivesDossierCreated_afterCommitOnly_withoutPersonalData()
            throws Exception {
        String key = key(ORG);
        String body =
                mockMvc.perform(
                                post("/api/public/v1/webhooks")
                                        .header("X-API-Key", key)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"url\":\""
                                                        + TARGET
                                                        + "\",\"event\":\"dossier.created\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.event").value("dossier.created"))
                        .andExpect(jsonPath("$.status").value("ACTIVE"))
                        .andExpect(jsonPath("$.secret").isNotEmpty())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        Long id = objectMapper.readTree(body).path("id").asLong();
        assertThat(subscriptions.findById(id).orElseThrow().getCreatedVia()).isEqualTo("API");
        mockMvc.perform(get("/api/public/v1/webhooks").header("X-API-Key", key))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].secret").doesNotExist());

        // Un dossier enregistré (ici sans passer par l'écran) part après le commit.
        Dossier saved = dossiers.save(dossier("Salma Événement"));

        List<WebhookDeliveryEntity> queued = deliveriesOf(id);
        assertThat(queued).hasSize(1);
        WebhookDeliveryEntity delivery = queued.get(0);
        assertThat(delivery.getStatus()).isEqualTo(WebhookDeliveryEntity.DeliveryStatus.PENDING);
        assertThat(delivery.getEventType()).isEqualTo("dossier.created");
        String json = objectMapper.writeValueAsString(delivery.getPayload());
        assertThat(json)
                .contains("\"event\":\"dossier.created\"")
                .contains("\"dossierId\":" + saved.getId())
                .contains("\"source\":\"Facebook\"")
                .doesNotContain("Salma")
                .doesNotContain("670009911");

        // Transaction annulée : rien ne part.
        TransactionTemplate tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(
                s -> {
                    dossiers.save(dossier("Annulé"));
                    s.setRollbackOnly();
                });
        assertThat(deliveriesOf(id)).hasSize(1);

        mockMvc.perform(delete("/api/public/v1/webhooks/" + id).header("X-API-Key", key))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/public/v1/webhooks/" + id).header("X-API-Key", key))
                .andExpect(status().isNotFound());
    }

    @Test
    void unknownEvents_screenSubscriptions_andOtherAgencies_areOutOfReach() throws Exception {
        String key = key(ORG);
        mockMvc.perform(
                        post("/api/public/v1/webhooks")
                                .header("X-API-Key", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"url\":\""
                                                + TARGET
                                                + "\",\"event\":\"dossier.deleted\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        post("/api/public/v1/webhooks")
                                .header("X-API-Key", key)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"url\":\"http://127.0.0.1/x\","
                                                + "\"event\":\"dossier.created\"}"))
                .andExpect(status().isBadRequest());

        // Un abonnement de l'écran Accès API n'est ni listé ni supprimable par une clé.
        WebhookSubscriptionEntity screen =
                webhookService.createSubscription(
                        ORG, "Écran", TARGET, "dossier.created", null, null);
        mockMvc.perform(get("/api/public/v1/webhooks").header("X-API-Key", key))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(
                        delete("/api/public/v1/webhooks/" + screen.getId())
                                .header("X-API-Key", key))
                .andExpect(status().isNotFound());

        // La clé d'une autre agence ne supprime pas l'abonnement de celle-ci.
        String body =
                mockMvc.perform(
                                post("/api/public/v1/webhooks")
                                        .header("X-API-Key", key)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"url\":\""
                                                        + TARGET
                                                        + "\",\"event\":"
                                                        + "\"appointment.scheduled\"}"))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).path("id").asLong();
        mockMvc.perform(delete("/api/public/v1/webhooks/" + id).header("X-API-Key", key(OTHER)))
                .andExpect(status().isNotFound());
        assertThat(subscriptions.findById(id)).isPresent();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void fiftyFailuresInARow_pauseTheSubscription_andWarnTheAdmins() {
        WebhookSubscriptionEntity sub =
                webhookService.createSubscription(
                        ORG, "Zap", TARGET, "dossier.created", null, null);
        sub.setConsecutiveFailures(WebhookService.PAUSE_AFTER_FAILURES - 1);
        subscriptions.save(sub);

        assertThat(webhookService.enqueue(ORG, "dossier.created", Map.of("event", "x")))
                .isEqualTo(1);
        worker.processPending();

        WebhookSubscriptionEntity paused = subscriptions.findById(sub.getId()).orElseThrow();
        assertThat(paused.getStatus()).isEqualTo(WebhookSubscriptionEntity.WebhookStatus.PAUSED);
        assertThat(paused.getConsecutiveFailures())
                .isEqualTo(WebhookService.PAUSE_AFTER_FAILURES);
        assertThat(deliveriesOf(sub.getId()))
                .singleElement()
                .extracting(WebhookDeliveryEntity::getStatus)
                .isEqualTo(WebhookDeliveryEntity.DeliveryStatus.FAILED);
        assertThat(events.stream(AgencyAlert.class))
                .singleElement()
                .satisfies(
                        a -> {
                            assertThat(a.agencyOrgIds()).containsExactly(ORG);
                            assertThat(a.roles()).containsExactly("ADMIN");
                            assertThat(a.path()).isEqualTo("/pro/parametres/api");
                        });

        // En pause, plus rien n'est mis en file ; réactivé, le compte repart de zéro.
        assertThat(webhookService.enqueue(ORG, "dossier.created", Map.of("event", "x")))
                .isZero();
        webhookService.updateSubscriptionStatus(
                sub.getId(), ORG, WebhookSubscriptionEntity.WebhookStatus.ACTIVE);
        assertThat(subscriptions.findById(sub.getId()).orElseThrow().getConsecutiveFailures())
                .isZero();
    }

    /** R-API-06 : l'historique se lit même quand un envoi attend encore son tour. */
    @Test
    void theHistoryShowsADeliveryStillWaiting() throws Exception {
        WebhookSubscriptionEntity sub = new WebhookSubscriptionEntity();
        sub.setOrgId(ORG);
        sub.setName("Écran");
        sub.setUrl(TARGET);
        sub.setEventType("dossier.created");
        sub.setSecret("secret");
        sub.setStatus(WebhookSubscriptionEntity.WebhookStatus.ACTIVE);
        sub = subscriptions.save(sub);
        WebhookDeliveryEntity waiting = new WebhookDeliveryEntity();
        waiting.setOrgId(ORG);
        waiting.setSubscriptionId(sub.getId());
        waiting.setEventType("dossier.created");
        waiting.setPayload(java.util.Map.of("dossierId", 1));
        waiting.setStatus(WebhookDeliveryEntity.DeliveryStatus.PENDING);
        waiting.setAttemptCount(0);
        deliveries.save(waiting);

        mockMvc.perform(
                        get("/api/v1/developer/webhooks/" + sub.getId() + "/deliveries")
                                .header(TENANT_HEADER, ORG)
                                .with(asUser(ORG, "admin-api", "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].lastAttemptAt").value(nullValue()));
    }
}
