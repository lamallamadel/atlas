package com.example.backend.listingalert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.NotificationEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.integrations.FeedPublicationService;
import com.example.backend.integrations.IntegrationFeedEntity;
import com.example.backend.integrations.IntegrationFeedRepository;
import com.example.backend.listingalert.ListingAlertRules.Portal;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 3, seconde demande : contrôle de nuit de la diffusion (EX-AGT-101, CA-AGT-049), liste
 * des alertes de l'agence, notification « Alerte de diffusion grave », chiffres de la carte.
 *
 * <p>Le contrôle de nuit ouvre une transaction par étape, que la transaction annulée d'un test ne
 * verrait pas : chaque test appelle le même contrôle dans sa propre transaction ({@link
 * ListingAlertChecker#nightInline}). La tournée des agences a son test ({@link
 * ListingAlertNightJobTest}).
 */
@BackendE2ETest
class ListingAlertNightBackendE2ETest extends BaseBackendE2ETest {

    private static final String URL = "/api/v1/listing-alerts";
    private static final String A = "ORG-NIGHT-A";
    private static final String B = "ORG-NIGHT-B";
    private static final String ADMIN = "u-admin";
    private static final String MANAGER = "u-manager";
    private static final String AGENT_1 = "u-agent-1";
    private static final String AGENT_2 = "u-agent-2";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ListingAlertChecker checker;
    @Autowired private ListingAlertRepository alerts;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AuditEventRepository audit;
    @Autowired private IntegrationFeedRepository feeds;
    @Autowired private FeedPublicationService feedPublication;
    @Autowired private NotificationRepository notifications;
    @Autowired private OrgScope orgScope;
    @Autowired private JdbcTemplate jdbc;

    @MockitoSpyBean private TeamDirectoryService team;

    private final LocalDateTime now = LocalDateTime.now();

    @BeforeEach
    void agenciesWithTheAgentOn() throws Exception {
        agencies.active(A);
        agencies.active(B);
        agent(A, true);
        doReturn(
                        new TeamDirectoryService.Team(
                                List.of(
                                        new TeamMemberResponse(ADMIN, "Admin", null, "ADMIN", true),
                                        new TeamMemberResponse(
                                                "u-admin-parti", "Parti", null, "ADMIN", false),
                                        new TeamMemberResponse(
                                                MANAGER, "Manager", null, "MANAGER", true),
                                        new TeamMemberResponse(
                                                AGENT_1, "Agent 1", null, "AGENT", true),
                                        new TeamMemberResponse(
                                                AGENT_2, "Agent 2", null, "AGENT", true),
                                        new TeamMemberResponse(
                                                "u-compta", "Compta", null, "ACCOUNTANT", true)),
                                true))
                .when(team)
                .team(A);
    }

    private void agent(String orgId, boolean on) throws Exception {
        mockMvc.perform(
                        put("/api/v1/agents/syndication")
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, ADMIN, "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private AnnonceCreateRequest complete(String address) {
        AnnonceCreateRequest r = new AnnonceCreateRequest();
        r.setTitle("Duplex 4 pièces, " + address);
        r.setDescription(
                "Duplex de 4 pièces, cuisine équipée, trois chambres, parking en sous-sol,"
                        + " ascenseur et gardien, à deux pas du tramway.");
        r.setType(AnnonceType.SALE);
        r.setCategory("Appartement");
        r.setAddress(address);
        r.setCity("Casablanca");
        r.setSurface(90.0);
        r.setPrice(new BigDecimal("900000"));
        r.setCurrency("MAD");
        r.setPhotos(
                List.of(
                        "https://cdn.example.ma/1.jpg",
                        "https://cdn.example.ma/2.jpg",
                        "https://cdn.example.ma/3.jpg"));
        return r;
    }

    /** Annonce créée puis publiée par {@code agent}, par l'API : aucune alerte à l'écriture. */
    private long published(String orgId, String agent, String address) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/annonces")
                                        .header(TENANT_HEADER, orgId)
                                        .with(asUser(orgId, agent, "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(complete(address))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        transition(orgId, ADMIN, "ADMIN", id, "ANN_T_PUBLISH", null).andExpect(status().isOk());
        orgScope.run(orgId, () -> checker.check(orgId, id));
        return id;
    }

    private ResultActions transition(
            String orgId, String user, String role, long id, String code, String reason)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("transitionCode", code);
        if (reason != null) {
            body.put("reasonCode", reason);
        }
        return mockMvc.perform(
                post("/api/v1/annonces/{id}/transitions", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    private IntegrationFeedEntity feed(
            String orgId,
            IntegrationFeedEntity.Kind kind,
            LocalDateTime created,
            LocalDateTime read) {
        IntegrationFeedEntity feed = new IntegrationFeedEntity();
        feed.setOrgId(orgId);
        feed.setKind(kind);
        feed.setToken(("tok-" + orgId + "-" + kind + "-0123456789abcdef0123456789").toLowerCase());
        feed.setCreatedAt(created);
        feed.setLastFetchedAt(read);
        return feeds.saveAndFlush(feed);
    }

    private void night(String orgId, LocalDateTime at) {
        checker.nightInline(orgId, at);
    }

    private ResultActions list(String orgId, String user, String role, String query)
            throws Exception {
        return mockMvc.perform(
                get(URL + query).header(TENANT_HEADER, orgId).with(asUser(orgId, user, role)));
    }

    private ResultActions ignore(String orgId, String user, String role, long id, String body)
            throws Exception {
        return mockMvc.perform(
                post(URL + "/{id}/ignore", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, user, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    private List<ListingAlert> all(String orgId) {
        return orgScope.as(
                orgId,
                () -> alerts.findAll().stream().filter(a -> orgId.equals(a.getOrgId())).toList());
    }

    private List<ListingAlert> open(String orgId) {
        return all(orgId).stream().filter(a -> a.getStatus() == ListingAlertStatus.OPEN).toList();
    }

    private ListingAlert open(String orgId, ListingAlertKind kind) {
        List<ListingAlert> found = open(orgId).stream().filter(a -> a.getKind() == kind).toList();
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    private AnnonceStatus statusOf(String orgId, long id) {
        return orgScope.as(orgId, () -> annonces.findById(id).orElseThrow().getStatus());
    }

    private List<NotificationEntity> serious(String orgId) {
        return orgScope.as(
                orgId,
                () ->
                        notifications.findAll().stream()
                                .filter(n -> orgId.equals(n.getOrgId()))
                                .filter(n -> ListingAlertNotifier.SUBJECT.equals(n.getSubject()))
                                .toList());
    }

    private ResultActions card(String orgId, String role) throws Exception {
        return mockMvc.perform(
                get("/api/v1/agents")
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-" + role.toLowerCase(), role)));
    }

    // ── Flux non lu ───────────────────────────────────────────────────────────

    /**
     * CA-AGT-049 et CA-AGT-065 : un flux lu il y a 49 heures ouvre une alerte grave sur le flux,
     * sans annonce ; celui lu il y a 2 heures n'en ouvre pas. La liste rend la date de dernière
     * lecture de chaque flux et rien d'autre du portail. La direction est prévenue, pas les agents.
     */
    @Test
    void aFeedUnreadForFortyNineHoursRaisesAnAlertOnTheFeed() throws Exception {
        long id = published(A, AGENT_1, "Marshan");
        feed(A, IntegrationFeedEntity.Kind.MUBAWAB, now.minusDays(40), now.minusHours(2));
        feed(A, IntegrationFeedEntity.Kind.AVITO, now.minusDays(40), now.minusHours(49));

        night(A, now);

        ListingAlert stale = open(A, ListingAlertKind.FEED_STALE);
        assertThat(stale.getAnnonceId()).isNull();
        assertThat(stale.getPortal()).isEqualTo(Portal.AVITO);
        assertThat(stale.getSeverity()).isEqualTo(ListingAlertSeverity.HIGH);
        assertThat(open(A)).hasSize(1);
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);

        list(A, MANAGER, "MANAGER", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts").value(hasSize(1)))
                .andExpect(jsonPath("$.alerts[0].kind").value("FEED_STALE"))
                .andExpect(jsonPath("$.alerts[0].portal").value("AVITO"))
                .andExpect(jsonPath("$.alerts[0].annonceId").value(nullValue()))
                .andExpect(jsonPath("$.alerts[0].severity").value("HIGH"))
                .andExpect(jsonPath("$.feeds[*].portal").value(contains("MUBAWAB", "AVITO")))
                .andExpect(jsonPath("$.feeds[0].stale").value(false))
                .andExpect(jsonPath("$.feeds[0].lastFetchedAt").isNotEmpty())
                .andExpect(jsonPath("$.feeds[1].stale").value(true))
                // EX-AGT-105 : une date de lecture, et rien sur ce que le portail a publié.
                .andExpect(jsonPath("$.feeds[0].published").doesNotExist())
                .andExpect(jsonPath("$.feeds[0].status").doesNotExist());

        assertThat(serious(A))
                .extracting(NotificationEntity::getRecipient)
                .containsExactlyInAnyOrder(ADMIN, MANAGER);
        assertThat(serious(A).get(0).getMessage())
                .isEqualTo("Avito n’a pas lu votre flux depuis 48 heures.");
        assertThat(serious(A).get(0).getActionUrl()).isEqualTo("/pro/annonces?onglet=alertes");

        // Une seconde nuit ne rouvre rien et ne prévient pas une seconde fois.
        night(A, now.plusDays(1));
        assertThat(open(A)).hasSize(1);
        assertThat(serious(A)).hasSize(2);
    }

    /**
     * EX-AGT-104 : l'alerte de flux est celle de l'agence. Un agent ne la lit pas et ne l'ignore
     * pas (404) ; il lit la date de lecture des flux. Le manager l'ignore avec un motif ; ignorée,
     * elle ne revient qu'après une nouvelle lecture suivie d'un nouveau silence.
     */
    @Test
    void onlyTheDirectionReadsAndIgnoresAFeedAlert() throws Exception {
        published(A, AGENT_1, "Marshan");
        feed(A, IntegrationFeedEntity.Kind.AVITO, now.minusDays(40), now.minusHours(49));
        night(A, now);
        long alertId = open(A, ListingAlertKind.FEED_STALE).getId();

        list(A, AGENT_1, "AGENT", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts").value(empty()))
                .andExpect(jsonPath("$.feeds[0].portal").value("AVITO"))
                .andExpect(jsonPath("$.feeds[0].stale").value(true));
        ignore(A, AGENT_1, "AGENT", alertId, "{\"reason\":\"Pas mon flux\"}")
                .andExpect(status().isNotFound());
        ignore(B, ADMIN, "ADMIN", alertId, "{\"reason\":\"Autre agence\"}")
                .andExpect(status().isNotFound());
        ignore(A, MANAGER, "MANAGER", alertId, "{\"reason\":\" \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("ALERT_REASON_REQUIRED")));
        assertThat(open(A)).hasSize(1);

        ignore(A, MANAGER, "MANAGER", alertId, "{\"reason\":\"Compte Avito en pause\"}")
                .andExpect(status().isNoContent());
        ignore(A, MANAGER, "MANAGER", alertId, "{\"reason\":\"Compte Avito en pause\"}")
                .andExpect(status().isNoContent());
        assertThat(open(A)).isEmpty();
        List<AuditEventEntity> traces =
                audit.findAll().stream()
                        .filter(e -> A.equals(e.getOrgId()))
                        .filter(e -> e.getDiff() != null && e.getDiff().containsKey("listingAlert"))
                        .toList();
        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).getDiff())
                .containsEntry("portal", "AVITO")
                .containsEntry("reason", "Compte Avito en pause");

        night(A, now.plusDays(1));
        assertThat(open(A)).isEmpty();
    }

    /** Le portail relit le flux : l'alerte se clôt sans attendre la nuit. */
    @Test
    void aFeedAlertClosesAsSoonAsThePortalReadsTheFeed() throws Exception {
        published(A, AGENT_1, "Marshan");
        IntegrationFeedEntity avito =
                feed(A, IntegrationFeedEntity.Kind.AVITO, now.minusDays(40), now.minusHours(49));
        night(A, now);
        long alertId = open(A, ListingAlertKind.FEED_STALE).getId();

        assertThat(feedPublication.read(avito.getToken(), false)).isPresent();

        assertThat(open(A)).isEmpty();
        assertThat(alerts.findById(alertId).orElseThrow().getStatus())
                .isEqualTo(ListingAlertStatus.FIXED);
        list(A, ADMIN, "ADMIN", "")
                .andExpect(jsonPath("$.alerts").value(empty()))
                .andExpect(jsonPath("$.feeds[0].stale").value(false));
    }

    /** Sans annonce publiée, le flux est vide : rien à signaler, et l'alerte ouverte se clôt. */
    @Test
    void anAgencyWithoutPublishedAnnonceHasNoFeedAlert() throws Exception {
        long id = published(A, AGENT_1, "Marshan");
        feed(A, IntegrationFeedEntity.Kind.MUBAWAB, now.minusDays(40), null);
        night(A, now);
        assertThat(open(A, ListingAlertKind.FEED_STALE).getSignature()).isEqualTo("never");

        transition(A, AGENT_1, "AGENT", id, "ANN_T_SUSPEND", "OWNER_PAUSE")
                .andExpect(status().isOk());
        night(A, now.plusHours(1));

        assertThat(open(A)).isEmpty();
    }

    // ── Bien conclu encore publié ─────────────────────────────────────────────

    /**
     * CA-AGT-049 : un dossier gagné sur une annonce publiée ouvre une alerte grave. L'annonce reste
     * publiée (EX-AGT-103) ; l'agent de l'annonce et la direction sont prévenus, pas le collègue. «
     * Dépublier » passe par la transition existante ; l'alerte se clôt au contrôle suivant.
     */
    @Test
    void aWonDossierOnAPublishedAnnonceRaisesAnAlertAndUnpublishingClosesIt() throws Exception {
        long id = published(A, AGENT_1, "Marshan");
        long other = published(A, AGENT_2, "Iberia");
        Long dossier =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(A)
                        .withAnnonceId(id)
                        .withStatus(DossierStatus.WON)
                        .persist()
                        .getId();

        night(A, now);

        ListingAlert sold = open(A, ListingAlertKind.SOLD_STILL_PUBLISHED);
        assertThat(sold.getAnnonceId()).isEqualTo(id);
        assertThat(sold.getSeverity()).isEqualTo(ListingAlertSeverity.HIGH);
        assertThat(sold.getSignature()).isEqualTo("dossier:" + dossier);
        assertThat(open(A)).hasSize(1);
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);
        assertThat(statusOf(A, other)).isEqualTo(AnnonceStatus.PUBLISHED);

        assertThat(serious(A))
                .extracting(NotificationEntity::getRecipient)
                .containsExactlyInAnyOrder(AGENT_1, ADMIN, MANAGER);
        assertThat(serious(A).get(0).getMessage())
                .isEqualTo(
                        "« Duplex 4 pièces, Marshan » : ce bien est vendu ou loué et son annonce"
                                + " est encore publiée.");
        assertThat(serious(A).get(0).getActionUrl())
                .isEqualTo("/pro/annonces/" + id + "?onglet=alertes");

        list(A, AGENT_1, "AGENT", "")
                .andExpect(jsonPath("$.alerts[*].kind").value(contains("SOLD_STILL_PUBLISHED")))
                .andExpect(jsonPath("$.alerts[0].annonceCreatedBy").value(AGENT_1))
                .andExpect(jsonPath("$.alerts[0].detail.dossierId").value(dossier.intValue()));
        list(A, AGENT_2, "AGENT", "").andExpect(jsonPath("$.alerts").value(empty()));
        list(B, ADMIN, "ADMIN", "").andExpect(jsonPath("$.alerts").value(empty()));

        // Le collègue ne dépublie pas l'annonce d'un autre ; son agent, si.
        transition(A, AGENT_1, "AGENT", id, "ANN_T_SUSPEND", null)
                .andExpect(status().isBadRequest());
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);
        transition(A, AGENT_1, "AGENT", id, "ANN_T_SUSPEND", "OWNER_PAUSE")
                .andExpect(status().isOk());
        assertThat(statusOf(A, id)).isNotEqualTo(AnnonceStatus.PUBLISHED);
        orgScope.run(A, () -> checker.check(A, id));

        assertThat(open(A)).isEmpty();
        assertThat(alerts.findById(sold.getId()).orElseThrow().getStatus())
                .isEqualTo(ListingAlertStatus.FIXED);
    }

    /**
     * CA-AGT-049 : l'annonce conclue est celle choisie à « Conclure la vente ». Un acheteur entré
     * par une annonce et qui en achète une autre ne fait signaler que la seconde ; s'il achète un
     * bien hors d'Atlas, aucune annonce n'est signalée.
     */
    @Test
    void theAlertFollowsTheAnnonceNamedWhenTheSaleWasConcluded() throws Exception {
        long entered = published(A, AGENT_1, "Marshan");
        long bought = published(A, AGENT_2, "Iberia");
        long elsewhere = published(A, AGENT_1, "Achakar");

        long buyer = lead(entered, "+212600000411");
        conclude(buyer, bought);
        long outside = lead(elsewhere, "+212600000412");
        conclude(outside, null);

        night(A, now);

        ListingAlert sold = open(A, ListingAlertKind.SOLD_STILL_PUBLISHED);
        assertThat(sold.getAnnonceId()).isEqualTo(bought);
        assertThat(sold.getSignature()).isEqualTo("dossier:" + buyer);
        assertThat(open(A)).hasSize(1);
        // L'agent de l'annonce vendue est prévenu, pas celui de l'annonce d'entrée.
        assertThat(serious(A))
                .extracting(NotificationEntity::getRecipient)
                .containsExactlyInAnyOrder(AGENT_2, ADMIN, MANAGER);
        assertThat(statusOf(A, entered)).isEqualTo(AnnonceStatus.PUBLISHED);
        assertThat(statusOf(A, bought)).isEqualTo(AnnonceStatus.PUBLISHED);
        assertThat(statusOf(A, elsewhere)).isEqualTo(AnnonceStatus.PUBLISHED);
    }

    /** Dossier acheteur ouvert sur {@code annonceId}, mené jusqu'à la visite par l'API. */
    private long lead(long annonceId, String phone) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/dossiers")
                                        .header(TENANT_HEADER, A)
                                        .with(asUser(A, ADMIN, "ADMIN"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                objectMapper.writeValueAsString(
                                                        Map.of(
                                                                "leadName",
                                                                "Samira Alami",
                                                                "leadPhone",
                                                                phone,
                                                                "caseType",
                                                                "CRM_LEAD_BUY",
                                                                "annonceId",
                                                                annonceId))))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        for (String code : List.of("CRM_QUALIFIED", "CRM_VISIT_PLANNED")) {
            mockMvc.perform(
                            patch("/api/v1/dossiers/{id}/status", id)
                                    .header(TENANT_HEADER, A)
                                    .with(asUser(A, ADMIN, "ADMIN"))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"statusCode\":\"" + code + "\"}"))
                    .andExpect(status().isOk());
        }
        return id;
    }

    /**
     * « Conclure la vente » sans retirer l'annonce ; {@code annonceId} vide : bien hors d'Atlas.
     */
    private void conclude(long dossierId, Long annonceId) throws Exception {
        Map<String, Object> sale = new HashMap<>();
        sale.put("finalPrice", 880000);
        sale.put("closedOn", java.time.LocalDate.now().toString());
        sale.put("annonceId", annonceId);
        mockMvc.perform(
                        post("/api/v1/dossiers/{id}/sale", dossierId)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, ADMIN, "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(sale)))
                .andExpect(status().isNoContent());
    }

    // ── Sans demande depuis 30 jours ──────────────────────────────────────────

    /**
     * CA-AGT-049 : publiée depuis 31 jours sans demande, l'annonce a une alerte « à surveiller »,
     * sans notification. Pas d'alerte à 29 jours, ni avec une demande reçue dans les 30 jours.
     */
    @Test
    void thirtyOneDaysWithoutARequestRaisesALowAlert() throws Exception {
        long silent = published(A, AGENT_1, "Boubana");
        long asked = published(A, AGENT_1, "Malabata");
        testDataBuilder.dossierBuilder().withOrgId(A).withAnnonceId(asked).persist();
        // La publication par l'API date l'annonce : le contrôle part de cette date.
        Annonce read = orgScope.as(A, () -> annonces.findById(silent).orElseThrow());
        assertThat(ListingAlertChecker.publishedAt(read)).isAfter(now.minusMinutes(5));

        night(A, now.plusDays(29));
        assertThat(open(A)).isEmpty();

        // À 31 jours, la demande de « Malabata » a 31 jours elle aussi : les deux sont signalées.
        night(A, now.plusDays(31));
        assertThat(open(A))
                .extracting(ListingAlert::getAnnonceId)
                .containsExactlyInAnyOrder(silent, asked);
        assertThat(open(A))
                .allSatisfy(
                        a -> {
                            assertThat(a.getKind()).isEqualTo(ListingAlertKind.NO_REQUEST_30D);
                            assertThat(a.getSeverity()).isEqualTo(ListingAlertSeverity.LOW);
                        });
        assertThat(serious(A)).isEmpty();
        assertThat(statusOf(A, silent)).isEqualTo(AnnonceStatus.PUBLISHED);

        // Une demande arrive sur « Boubana » : au contrôle suivant, son alerte se clôt.
        testDataBuilder.dossierBuilder().withOrgId(A).withAnnonceId(silent).persist();
        night(A, now.plusDays(1));
        assertThat(open(A)).isEmpty();
    }

    // ── Ce que la nuit refait ─────────────────────────────────────────────────

    /**
     * Le prix d'une voisine déplace la fourchette du quartier sans écriture de l'annonce : c'est le
     * contrôle de nuit qui relève alors le prix hors fourchette.
     */
    @Test
    void theNightCheckSeesAPriceRangeMovedByTheNeighbours() throws Exception {
        long id = published(A, AGENT_1, "Maârif");
        assertThat(open(A)).isEmpty();
        double[] surfaces = {80, 90, 100};
        String[] prices = {"250000", "300000", "330000"};
        for (int i = 0; i < surfaces.length; i++) {
            testDataBuilder
                    .annonceBuilder()
                    .withOrgId(B)
                    .withTitle("Voisine Maârif " + i)
                    .withType(AnnonceType.SALE)
                    .withCategory("Appartement")
                    .withCity("Casablanca")
                    .withAddress("Maârif")
                    .withSurface(surfaces[i])
                    .withPrice(new BigDecimal(prices[i]))
                    .withCurrency("MAD")
                    .withStatus(AnnonceStatus.PUBLISHED)
                    .persist();
        }

        night(A, now);

        ListingAlert price = open(A, ListingAlertKind.PRICE_OUTLIER);
        assertThat(price.getAnnonceId()).isEqualTo(id);
        assertThat(price.getDetail()).containsEntry("direction", "ABOVE");
        // L'agence voisine n'a pas allumé son agent : la nuit ne lui ouvre rien.
        night(B, now);
        assertThat(all(B)).isEmpty();
    }

    /** Une alerte restée ouverte sur une annonce qui n'est plus publiée se clôt la nuit. */
    @Test
    void theNightCheckClosesAnAlertWhoseAnnonceIsNoLongerPublished() throws Exception {
        long kept = published(A, AGENT_1, "Marshan");
        long gone = published(A, AGENT_1, "Iberia");
        testDataBuilder
                .dossierBuilder()
                .withOrgId(A)
                .withAnnonceId(gone)
                .withStatus(DossierStatus.WON)
                .persist();
        night(A, now);
        long alertId = open(A, ListingAlertKind.SOLD_STILL_PUBLISHED).getId();
        // Le statut change sans passer par le contrôle d'écriture.
        jdbc.update("UPDATE annonce SET status = 'ARCHIVED' WHERE id = ?", gone);
        orgScope.run(
                A,
                () -> annonces.findById(gone).ifPresent(a -> a.setStatus(AnnonceStatus.ARCHIVED)));

        night(A, now.plusDays(1));

        assertThat(open(A)).isEmpty();
        assertThat(alerts.findById(alertId).orElseThrow().getStatus())
                .isEqualTo(ListingAlertStatus.FIXED);
        assertThat(statusOf(A, kept)).isEqualTo(AnnonceStatus.PUBLISHED);
    }

    /** Agent éteint ou agence en lecture seule : la nuit n'ouvre rien et ne compte rien. */
    @Test
    void theNightCheckDoesNothingWhileTheAgentDoesNotWork() throws Exception {
        long id = published(A, AGENT_1, "Marshan");
        testDataBuilder
                .dossierBuilder()
                .withOrgId(A)
                .withAnnonceId(id)
                .withStatus(DossierStatus.WON)
                .persist();
        feed(A, IntegrationFeedEntity.Kind.AVITO, now.minusDays(40), now.minusHours(49));

        agent(A, false);
        night(A, now);
        assertThat(all(A)).isEmpty();

        agent(A, true);
        agencies.readOnly(A);
        night(A, now);
        assertThat(all(A)).isEmpty();
        assertThat(serious(A)).isEmpty();

        agencies.active(A);
        night(A, now);
        assertThat(open(A))
                .extracting(ListingAlert::getKind)
                .containsExactlyInAnyOrder(
                        ListingAlertKind.FEED_STALE, ListingAlertKind.SOLD_STILL_PUBLISHED);
    }

    // ── Carte de l'écran Agents IA ────────────────────────────────────────────

    /**
     * Carte « Diffusion des annonces » : annonces contrôlées, alertes ouvertes et alertes corrigées
     * sur 7 jours, et ce qu'il reste à traiter. Une alerte ignorée n'est pas une alerte corrigée.
     * Agent éteint, rien n'est « à traiter ».
     */
    @Test
    void theAgentCardCountsCheckedAnnoncesAndAlerts() throws Exception {
        long sold = published(A, AGENT_1, "Marshan");
        long quiet = published(A, AGENT_2, "Iberia");
        published(A, AGENT_2, "Gauthier");
        testDataBuilder
                .dossierBuilder()
                .withOrgId(A)
                .withAnnonceId(sold)
                .withStatus(DossierStatus.WON)
                .persist();
        night(A, now.plusDays(31));
        assertThat(open(A)).hasSize(3);

        card(A, "ADMIN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agents[3].key").value("SYNDICATION"))
                .andExpect(jsonPath("$.agents[3].figures[0].code").value("LISTINGS_CHECKED"))
                .andExpect(jsonPath("$.agents[3].figures[0].value").value(3))
                .andExpect(jsonPath("$.agents[3].figures[1].code").value("ALERTS_OPEN"))
                .andExpect(jsonPath("$.agents[3].figures[1].value").value(3))
                .andExpect(jsonPath("$.agents[3].figures[2].code").value("ALERTS_FIXED"))
                .andExpect(jsonPath("$.agents[3].figures[2].value").value(0))
                .andExpect(jsonPath("$.agents[3].todo").value(3));

        // Une alerte corrigée (le bien est dépublié), une alerte ignorée.
        transition(A, ADMIN, "ADMIN", sold, "ANN_T_SUSPEND", "OWNER_PAUSE")
                .andExpect(status().isOk());
        orgScope.run(A, () -> checker.check(A, sold));
        long ignored =
                open(A).stream()
                        .filter(a -> a.getAnnonceId() == quiet)
                        .findFirst()
                        .orElseThrow()
                        .getId();
        ignore(A, MANAGER, "MANAGER", ignored, "{\"reason\":\"Bien atypique\"}")
                .andExpect(status().isNoContent());

        card(A, "MANAGER")
                .andExpect(jsonPath("$.agents[3].figures[0].value").value(3))
                .andExpect(jsonPath("$.agents[3].figures[1].value").value(3))
                .andExpect(jsonPath("$.agents[3].figures[2].value").value(1))
                .andExpect(jsonPath("$.agents[3].todo").value(1));
        // L'agence voisine ne compte rien de tout cela.
        card(B, "ADMIN")
                .andExpect(jsonPath("$.agents[3].figures[0].value").value(0))
                .andExpect(jsonPath("$.agents[3].figures[1].value").value(0))
                .andExpect(jsonPath("$.agents[3].todo").value(nullValue()));

        agent(A, false);
        card(A, "ADMIN").andExpect(jsonPath("$.agents[3].todo").value(nullValue()));
    }

    // ── Base ──────────────────────────────────────────────────────────────────

    /**
     * La base tient la forme d'une alerte de flux : un portail et pas d'annonce, une seule ouverte
     * par agence et par portail ; une alerte d'annonce n'a pas de portail.
     */
    @Test
    void theDatabaseKeepsFeedAlertsApartFromAnnonceAlerts() throws Exception {
        long id = published(A, AGENT_1, "Marshan");
        String insert =
                "INSERT INTO listing_alert (org_id, annonce_id, portal, kind, severity, status,"
                        + " open_slot, signature, detected_at) VALUES (?, ?, ?, ?, 'HIGH', 'OPEN',"
                        + " 1, 'x', CURRENT_TIMESTAMP)";
        jdbc.update(insert, A, null, "AVITO", "FEED_STALE");

        assertThatThrownBy(() -> jdbc.update(insert, A, null, "AVITO", "FEED_STALE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, A, id, "AVITO", "FEED_STALE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, A, null, null, "FEED_STALE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, A, null, "SAROUTY", "FEED_STALE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, A, id, "AVITO", "SOLD_STILL_PUBLISHED"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(insert, A, null, null, "SOLD_STILL_PUBLISHED"))
                .isInstanceOf(DataIntegrityViolationException.class);
        // L'autre portail garde sa propre alerte ouverte.
        jdbc.update(insert, A, null, "MUBAWAB", "FEED_STALE");
    }
}
