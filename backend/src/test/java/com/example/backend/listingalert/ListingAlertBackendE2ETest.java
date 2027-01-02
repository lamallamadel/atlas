package com.example.backend.listingalert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.AnnonceCreateRequest;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.AuditEventEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.integrations.IntegrationFeedEntity;
import com.example.backend.integrations.IntegrationFeedRepository;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AuditEventRepository;
import com.example.backend.support.AgencyStates;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

/**
 * SF-33, lot 3 : alertes de diffusion d'une annonce. Le contrôle relève, un membre corrige ou
 * ignore ; aucune alerte ne change le statut d'une annonce.
 *
 * <p>L'écoute « après validation » ne se déclenche pas dans la transaction annulée d'un test :
 * chaque test vérifie que l'écriture demande bien le contrôle ({@link ListingCheckRequested}), puis
 * appelle le contrôle lui-même, comme le fait l'écoute.
 */
@BackendE2ETest
@RecordApplicationEvents
class ListingAlertBackendE2ETest extends BaseBackendE2ETest {

    private static final String URL = "/api/v1/listing-alerts";
    private static final String A = "ORG-ALERT-A";
    private static final String B = "ORG-ALERT-B";
    private static final String AGENT_1 = "u-agent-1";
    private static final String AGENT_2 = "u-agent-2";

    @Autowired private AgencyStates agencies;
    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private ListingAlertChecker checker;
    @Autowired private ListingAlertRepository alerts;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AuditEventRepository audit;
    @Autowired private IntegrationFeedRepository feeds;
    @Autowired private OrgScope orgScope;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEvents events;

    @BeforeEach
    void agenciesWithTheAgentOn() throws Exception {
        agencies.active(A);
        agencies.active(B);
        agent(A, true);
    }

    // ── Gestes ────────────────────────────────────────────────────────────────

    @Test
    void portalTextRequiresAiAndNeverEditsTheListing() throws Exception {
        var id = published(A, AGENT_1, complete("Maârif", 70, "700000"));
        String path = "/api/v1/annonces/" + id + "/portal-text";
        String body = "{\"portal\":\"AVITO\",\"language\":\"fr\"}";
        mockMvc.perform(
                        post(path)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, AGENT_1, "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isConflict());
        mockMvc.perform(
                        post(path)
                                .header(TENANT_HEADER, B)
                                .with(asUser(B, AGENT_2, "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        post(path)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "c", "ACCOUNTANT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(
                        post(path)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, AGENT_1, "AGENT"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
        assertThat(annonces.findById(id).orElseThrow().getTitle())
                .isEqualTo("Appartement lumineux au Maârif");
    }

    private void agent(String orgId, boolean on) throws Exception {
        mockMvc.perform(
                        put("/api/v1/agents/syndication")
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"enabled\":" + on + "}"))
                .andExpect(status().isOk());
    }

    private AnnonceCreateRequest complete(String address, double surface, String price) {
        AnnonceCreateRequest r = new AnnonceCreateRequest();
        r.setTitle("Appartement lumineux au Maârif");
        r.setDescription(
                "Bel appartement de 3 pièces, cuisine équipée, deux chambres, parking en sous-sol,"
                        + " ascenseur et gardien, à deux pas du tramway.");
        r.setType(AnnonceType.SALE);
        r.setCategory("Appartement");
        r.setAddress(address);
        r.setCity("Casablanca");
        r.setSurface(surface);
        r.setPrice(new BigDecimal(price));
        r.setCurrency("MAD");
        r.setPhotos(
                List.of(
                        "https://cdn.example.ma/1.jpg",
                        "https://cdn.example.ma/2.jpg",
                        "https://cdn.example.ma/3.jpg"));
        return r;
    }

    /** Annonce créée puis publiée par {@code agent}, par l'API. */
    private long published(String orgId, String agent, AnnonceCreateRequest r) throws Exception {
        String body =
                mockMvc.perform(
                                post("/api/v1/annonces")
                                        .header(TENANT_HEADER, orgId)
                                        .with(asUser(orgId, agent, "AGENT"))
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(objectMapper.writeValueAsString(r)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        transition(orgId, id, "ANN_T_PUBLISH", null).andExpect(status().isOk());
        check(orgId, id);
        return id;
    }

    private ResultActions transition(String orgId, long id, String code, String reason)
            throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("transitionCode", code);
        if (reason != null) {
            body.put("reasonCode", reason);
        }
        return mockMvc.perform(
                post("/api/v1/annonces/{id}/transitions", id)
                        .header(TENANT_HEADER, orgId)
                        .with(asUser(orgId, "u-admin", "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)));
    }

    /** Modifie l'annonce par l'API, vérifie que le contrôle est demandé, puis le fait. */
    private void update(String orgId, long id, Map<String, Object> changes) throws Exception {
        long before = requested(orgId, id);
        mockMvc.perform(
                        put("/api/v1/annonces/{id}", id)
                                .header(TENANT_HEADER, orgId)
                                .with(asUser(orgId, "u-admin", "ADMIN"))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(changes)))
                .andExpect(status().isOk());
        assertThat(requested(orgId, id)).isEqualTo(before + 1);
        check(orgId, id);
    }

    private long requested(String orgId, long id) {
        return events.stream(ListingCheckRequested.class)
                .filter(e -> e.orgId().equals(orgId) && e.annonceId() == id)
                .count();
    }

    private void check(String orgId, long id) {
        orgScope.run(orgId, () -> checker.check(orgId, id));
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

    private static ResultActions refused(ResultActions r, int status, String code)
            throws Exception {
        return r.andExpect(status().is(status))
                .andExpect(jsonPath("$.detail").value(containsString(code)));
    }

    private List<ListingAlert> of(String orgId, long annonceId) {
        return orgScope.as(
                orgId,
                () -> alerts.findByOrgIdAndAnnonceIdOrderByDetectedAtDescIdDesc(orgId, annonceId));
    }

    private ListingAlert open(String orgId, long annonceId, ListingAlertKind kind) {
        return of(orgId, annonceId).stream()
                .filter(a -> a.getKind() == kind && a.getStatus() == ListingAlertStatus.OPEN)
                .findFirst()
                .orElseThrow();
    }

    private AnnonceStatus statusOf(String orgId, long id) {
        return orgScope.as(orgId, () -> annonces.findById(id).orElseThrow().getStatus());
    }

    /** Trois annonces publiées d'une autre agence au Maârif, autour de 10 000 DH le m². */
    private void districtReferences() {
        double[] surfaces = {80, 90, 100};
        String[] prices = {"760000", "900000", "1050000"};
        for (int i = 0; i < surfaces.length; i++) {
            testDataBuilder
                    .annonceBuilder()
                    .withOrgId(B)
                    .withTitle("Référence Maârif " + i)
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
    }

    /** Annonce publiée d'un agent, sans photo : une alerte « Photos » ouverte. */
    private long withPhotosAlert(String agent, String address) throws Exception {
        long id = published(A, agent, complete(address, 70, "700000"));
        update(A, id, Map.of("photos", List.of()));
        return id;
    }

    private List<AuditEventEntity> ignoredEvents(String orgId) {
        return audit.findAll().stream()
                .filter(e -> orgId.equals(e.getOrgId()))
                .filter(e -> e.getDiff() != null && e.getDiff().containsKey("listingAlert"))
                .toList();
    }

    // ── Contrôles ─────────────────────────────────────────────────────────────

    /**
     * CA-AGT-048 : une annonce publiée, sans photo et à un prix triple de la médiane du quartier, a
     * deux alertes. Elle reste publiée (EX-AGT-103) ; la cause corrigée, les alertes se closent.
     */
    @Test
    void aPublishedAnnonceWithoutPhotoAtATriplePriceHasTwoAlerts() throws Exception {
        districtReferences();
        long id = published(A, AGENT_1, complete("Maârif", 70, "700000"));

        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.running").value(true))
                .andExpect(jsonPath("$.readable").value(true))
                .andExpect(jsonPath("$.alerts").value(empty()));

        update(A, id, Map.of("photos", List.of(), "price", 2_100_000));

        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.alerts[*].kind")
                                .value(containsInAnyOrder("PHOTOS", "PRICE_OUTLIER")))
                .andExpect(jsonPath("$.alerts[*].severity").value(contains("MEDIUM", "MEDIUM")))
                .andExpect(jsonPath("$.alerts[*].status").value(contains("OPEN", "OPEN")))
                .andExpect(
                        jsonPath("$.alerts[0].annonceTitle")
                                .value("Appartement lumineux au Maârif"));
        Map<String, Object> photos = open(A, id, ListingAlertKind.PHOTOS).getDetail();
        assertThat(photos).containsEntry("count", 0).containsEntry("min", 3);
        Map<String, Object> price = open(A, id, ListingAlertKind.PRICE_OUTLIER).getDetail();
        assertThat(price).containsEntry("direction", "ABOVE").containsEntry("area", "Maârif");
        assertThat(price).containsEntry("comparables", 3).containsEntry("percent", 40);
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);

        update(
                A,
                id,
                Map.of(
                        "photos",
                        List.of("https://x.ma/1.jpg", "https://x.ma/2.jpg", "https://x.ma/3.jpg"),
                        "price",
                        700_000));

        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(jsonPath("$.alerts").value(empty()));
        list(A, "u-admin", "ADMIN", "?status=ALL&annonceId=" + id)
                .andExpect(jsonPath("$.alerts[*].status").value(contains("FIXED", "FIXED")))
                .andExpect(jsonPath("$.alerts[0].closedByName").value(nullValue()));
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);
    }

    /**
     * D-AGT-25 : l'alerte de prix lit les mêmes annonces comparables que l'estimation. Trois
     * voisines en euros ne font pas une fourchette en dirhams : aucune alerte de prix.
     */
    @Test
    void neighboursInAnotherCurrencyGiveNoPriceAlert() throws Exception {
        double[] surfaces = {80, 90, 100};
        String[] prices = {"760000", "900000", "1050000"};
        for (int i = 0; i < surfaces.length; i++) {
            testDataBuilder
                    .annonceBuilder()
                    .withOrgId(B)
                    .withTitle("Référence en euros " + i)
                    .withType(AnnonceType.SALE)
                    .withCategory("Appartement")
                    .withCity("Casablanca")
                    .withAddress("Maârif")
                    .withSurface(surfaces[i])
                    .withPrice(new BigDecimal(prices[i]))
                    .withCurrency("EUR")
                    .withStatus(AnnonceStatus.PUBLISHED)
                    .persist();
        }
        long id = published(A, AGENT_1, complete("Maârif", 70, "2100000"));

        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts").value(empty()));
    }

    /**
     * Un second contrôle sans changement n'ouvre rien de plus ; une valeur qui change met à jour.
     */
    @Test
    void aSecondCheckKeepsOneAlertAndRefreshesItsValues() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        Long alertId = open(A, id, ListingAlertKind.PHOTOS).getId();

        check(A, id);
        update(A, id, Map.of("photos", List.of("https://x.ma/1.jpg")));

        assertThat(of(A, id)).hasSize(1);
        ListingAlert same = open(A, id, ListingAlertKind.PHOTOS);
        assertThat(same.getId()).isEqualTo(alertId);
        assertThat(same.getDetail()).containsEntry("count", 1);
    }

    /** La base refuse une seconde alerte ouverte de la même nature sur la même annonce. */
    @Test
    void theDatabaseRefusesASecondOpenAlertOfTheSameKind() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        alerts.flush();

        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "insert into listing_alert (org_id, annonce_id, kind,"
                                                + " severity, status, open_slot, signature,"
                                                + " detected_at) values (?, ?, 'PHOTOS', 'MEDIUM',"
                                                + " 'OPEN', 1, 'x', CURRENT_TIMESTAMP)",
                                        A,
                                        id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Agent IA éteint : aucun contrôle, et l'écran le sait ({@code running}). */
    @Test
    void nothingIsRaisedWhileTheAgentIsOff() throws Exception {
        agent(A, false);
        long id = published(A, AGENT_1, complete("Gauthier", 70, "700000"));
        update(A, id, Map.of("photos", List.of()));

        assertThat(of(A, id)).isEmpty();
        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(jsonPath("$.running").value(false))
                .andExpect(jsonPath("$.alerts").value(empty()));

        agent(A, true);
        update(A, id, Map.of("title", "Appartement lumineux à Gauthier"));
        assertThat(of(A, id))
                .extracting(ListingAlert::getKind)
                .containsExactly(ListingAlertKind.PHOTOS);
    }

    /** Une annonce qui n'est plus publiée perd ses alertes ouvertes, agent IA allumé ou non. */
    @Test
    void anAnnonceNoLongerPublishedLosesItsOpenAlerts() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        agent(A, false);

        long before = requested(A, id);
        transition(A, id, "ANN_T_SUSPEND", "OWNER_PAUSE").andExpect(status().isOk());
        assertThat(requested(A, id)).isEqualTo(before + 1);
        check(A, id);

        assertThat(of(A, id))
                .extracting(ListingAlert::getStatus)
                .containsExactly(ListingAlertStatus.FIXED);
    }

    /**
     * Doublon dans l'agence : même adresse, même surface, même transaction. L'alerte est sur la
     * plus récente et nomme l'autre ; elle se clôt quand l'autre quitte la publication.
     */
    @Test
    void aTwinInTheSameAgencyRaisesADuplicateOnTheNewerOne() throws Exception {
        long older = published(A, AGENT_1, complete("12 rue des Orangers", 70, "700000"));
        long newer = published(A, AGENT_2, complete(" 12  Rue des orangers ", 70, "720000"));
        // Même adresse dans une autre agence : ce n'est pas un doublon de l'agence.
        published(B, "u-b", complete("12 rue des Orangers", 70, "710000"));

        assertThat(of(A, older)).isEmpty();
        ListingAlert duplicate = open(A, newer, ListingAlertKind.DUPLICATE);
        assertThat(duplicate.getDetail().get("annonceId")).hasToString(String.valueOf(older));
        assertThat(duplicate.getDetail()).containsEntry("title", "Appartement lumineux au Maârif");

        transition(A, older, "ANN_T_SUSPEND", "OWNER_PAUSE").andExpect(status().isOk());
        check(A, older);

        assertThat(of(A, newer))
                .extracting(ListingAlert::getStatus)
                .containsExactly(ListingAlertStatus.FIXED);
    }

    /** L'annonce plus ancienne supprimée, l'alerte de doublon de l'autre se clôt. */
    @Test
    void deletingTheOlderTwinClosesTheDuplicateAlert() throws Exception {
        long older = published(A, AGENT_1, complete("3 rue Ibn Sina", 70, "700000"));
        long newer = published(A, AGENT_1, complete("3 rue Ibn Sina", 70, "720000"));
        assertThat(open(A, newer, ListingAlertKind.DUPLICATE)).isNotNull();

        long before = requested(A, older);
        mockMvc.perform(
                        delete("/api/v1/annonces/{id}", older)
                                .header(TENANT_HEADER, A)
                                .with(asUser(A, "u-admin", "ADMIN")))
                .andExpect(status().is2xxSuccessful());
        assertThat(requested(A, older)).isEqualTo(before + 1);
        annonces.flush();
        check(A, older);

        assertThat(of(A, newer))
                .extracting(ListingAlert::getStatus)
                .containsExactly(ListingAlertStatus.FIXED);
    }

    /** Champ que le flux d'un portail écrit : relevé seulement si l'agence a ce flux. */
    @Test
    void anEmptyFieldIsRaisedOnlyForThePortalsTheAgencyFeeds() throws Exception {
        long id = published(A, AGENT_1, complete("Gauthier", 70, "700000"));
        update(A, id, Map.of("category", ""));
        assertThat(of(A, id)).isEmpty();

        IntegrationFeedEntity feed = new IntegrationFeedEntity();
        feed.setOrgId(A);
        feed.setKind(IntegrationFeedEntity.Kind.MUBAWAB);
        feed.setToken("tok-alert-a");
        feeds.saveAndFlush(feed);
        check(A, id);

        ListingAlert missing = open(A, id, ListingAlertKind.MISSING_FIELD);
        assertThat(missing.getSignature()).isEqualTo("MUBAWAB:CATEGORY");
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);
    }

    // ── Ignorer ───────────────────────────────────────────────────────────────

    /**
     * CA-AGT-050 : ignorer sans motif répond 400 et n'écrit rien ; avec un motif, l'alerte est
     * ignorée, le motif et le nom gardés, l'annonce inchangée. Rejouer ne laisse qu'une trace.
     */
    @Test
    void ignoringNeedsAReasonAndNeverTouchesTheAnnonce() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        long alertId = open(A, id, ListingAlertKind.PHOTOS).getId();

        refused(ignore(A, "u-admin", "ADMIN", alertId, "{}"), 400, "ALERT_REASON_REQUIRED");
        refused(
                ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"   \"}"),
                400,
                "ALERT_REASON_REQUIRED");
        refused(
                ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"" + "x".repeat(301) + "\"}"),
                400,
                "ALERT_REASON_TOO_LONG");
        assertThat(open(A, id, ListingAlertKind.PHOTOS).getId()).isEqualTo(alertId);
        assertThat(ignoredEvents(A)).isEmpty();

        ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\" Photos du promoteur à venir \"}")
                .andExpect(status().isNoContent());

        list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                .andExpect(jsonPath("$.alerts").value(empty()));
        list(A, "u-admin", "ADMIN", "?status=IGNORED&annonceId=" + id)
                .andExpect(jsonPath("$.alerts", hasSize(1)))
                .andExpect(jsonPath("$.alerts[0].status").value("IGNORED"))
                .andExpect(
                        jsonPath("$.alerts[0].ignoreReason").value("Photos du promoteur à venir"));
        ListingAlert ignored = of(A, id).get(0);
        assertThat(ignored.getClosedBy()).isEqualTo("u-admin");
        assertThat(ignored.getClosedAt()).isNotNull();
        assertThat(statusOf(A, id)).isEqualTo(AnnonceStatus.PUBLISHED);
        assertThat(ignoredEvents(A)).hasSize(1);
        assertThat(ignoredEvents(A).get(0).getDiff())
                .containsEntry("kind", "PHOTOS")
                .containsEntry("reason", "Photos du promoteur à venir");

        // Rejeu : même réponse, rien de plus.
        ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"Autre motif\"}")
                .andExpect(status().isNoContent());
        assertThat(of(A, id).get(0).getIgnoreReason()).isEqualTo("Photos du promoteur à venir");
        assertThat(ignoredEvents(A)).hasSize(1);
    }

    /** Ignorée, l'alerte ne revient pas tant que ce qui est relevé ne change pas. */
    @Test
    void anIgnoredAlertComesBackOnlyWhenWhatIsFoundChanges() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        ignore(
                        A,
                        "u-admin",
                        "ADMIN",
                        open(A, id, ListingAlertKind.PHOTOS).getId(),
                        "{\"reason\":\"Terrain nu, pas de photo\"}")
                .andExpect(status().isNoContent());

        update(A, id, Map.of("title", "Appartement lumineux à Gauthier"));
        assertThat(of(A, id))
                .extracting(ListingAlert::getStatus)
                .containsExactly(ListingAlertStatus.IGNORED);

        update(A, id, Map.of("photos", List.of("https://x.ma/1.jpg")));
        assertThat(of(A, id))
                .extracting(ListingAlert::getStatus)
                .containsExactlyInAnyOrder(ListingAlertStatus.IGNORED, ListingAlertStatus.OPEN);
    }

    /** Une alerte close par le contrôle ne s'ignore plus : 409, rien d'écrit. */
    @Test
    void aFixedAlertCannotBeIgnored() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        long alertId = open(A, id, ListingAlertKind.PHOTOS).getId();
        update(
                A,
                id,
                Map.of(
                        "photos",
                        List.of("https://x.ma/1.jpg", "https://x.ma/2.jpg", "https://x.ma/3.jpg")));

        refused(
                ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"Trop tard\"}"),
                409,
                "ALERT_ALREADY_CLOSED");
        assertThat(of(A, id).get(0).getStatus()).isEqualTo(ListingAlertStatus.FIXED);
        assertThat(ignoredEvents(A)).isEmpty();
    }

    // ── Droits ────────────────────────────────────────────────────────────────

    /**
     * CA-AGT-051 : un agent ne lit et n'ignore que les alertes de ses annonces ; le manager et
     * l'administrateur, toutes ; le comptable, aucune.
     */
    @Test
    void anAgentReadsAndIgnoresOnlyTheAlertsOfHisAnnonces() throws Exception {
        long mine = withPhotosAlert(AGENT_1, "Gauthier");
        long other = withPhotosAlert(AGENT_2, "Bourgogne");
        long otherAlert = open(A, other, ListingAlertKind.PHOTOS).getId();

        list(A, AGENT_1, "AGENT", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[*].annonceId").value(contains((int) mine)));
        list(A, AGENT_1, "AGENT", "?annonceId=" + other)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readable").value(false))
                .andExpect(jsonPath("$.alerts").value(empty()));
        list(A, "u-manager", "MANAGER", "")
                .andExpect(
                        jsonPath("$.alerts[*].annonceId")
                                .value(containsInAnyOrder((int) mine, (int) other)));
        list(A, "u-admin", "ADMIN", "").andExpect(jsonPath("$.alerts", hasSize(2)));
        list(A, "u-compta", "ACCOUNTANT", "").andExpect(status().isForbidden());

        ignore(A, AGENT_1, "AGENT", otherAlert, "{\"reason\":\"Pas la mienne\"}")
                .andExpect(status().isNotFound());
        ignore(A, "u-compta", "ACCOUNTANT", otherAlert, "{\"reason\":\"Comptable\"}")
                .andExpect(status().isForbidden());
        assertThat(open(A, other, ListingAlertKind.PHOTOS).getId()).isEqualTo(otherAlert);

        ignore(A, AGENT_2, "AGENT", otherAlert, "{\"reason\":\"Visite virtuelle à la place\"}")
                .andExpect(status().isNoContent());
        assertThat(of(A, other).get(0).getClosedBy()).isEqualTo(AGENT_2);
        ignore(
                        A,
                        "u-manager",
                        "MANAGER",
                        open(A, mine, ListingAlertKind.PHOTOS).getId(),
                        "{\"reason\":\"Vu avec l'agent\"}")
                .andExpect(status().isNoContent());
    }

    /** Une autre agence ne lit ni n'ignore rien : 404 sur l'annonce comme sur l'alerte. */
    @Test
    void anotherAgencySeesNothing() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        long alertId = open(A, id, ListingAlertKind.PHOTOS).getId();

        list(B, "u-b", "ADMIN", "").andExpect(jsonPath("$.alerts").value(empty()));
        list(B, "u-b", "ADMIN", "?annonceId=" + id).andExpect(status().isNotFound());
        ignore(B, "u-b", "ADMIN", alertId, "{\"reason\":\"Autre agence\"}")
                .andExpect(status().isNotFound());
        assertThat(open(A, id, ListingAlertKind.PHOTOS).getId()).isEqualTo(alertId);
    }

    /** Module fermé : 403 sur les deux routes. Lecture seule : on lit, on n'ignore pas (402). */
    @Test
    void aClosedModuleRefusesAndAReadOnlyAgencyOnlyReads() throws Exception {
        long id = withPhotosAlert(AGENT_1, "Gauthier");
        long alertId = open(A, id, ListingAlertKind.PHOTOS).getId();

        agencies.moduleOff(A, Feature.MODULE_AGENT_SYNDICATION);
        try {
            refused(list(A, "u-admin", "ADMIN", ""), 403, "FEATURE_DISABLED");
            refused(
                    ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"Module fermé\"}"),
                    403,
                    "FEATURE_DISABLED");
        } finally {
            agencies.moduleOn(A, Feature.MODULE_AGENT_SYNDICATION);
        }

        agencies.readOnly(A);
        try {
            list(A, "u-admin", "ADMIN", "?annonceId=" + id)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.running").value(false))
                    .andExpect(jsonPath("$.alerts", hasSize(1)));
            refused(
                    ignore(A, "u-admin", "ADMIN", alertId, "{\"reason\":\"Lecture seule\"}"),
                    402,
                    "SUBSCRIPTION_READ_ONLY");
        } finally {
            agencies.active(A);
        }
        assertThat(open(A, id, ListingAlertKind.PHOTOS).getId()).isEqualTo(alertId);
        assertThat(ignoredEvents(A)).isEmpty();
    }

    @Test
    void anUnknownStatusIsRefused() throws Exception {
        refused(list(A, "u-admin", "ADMIN", "?status=DONE"), 400, "INVALID_STATUS");
    }
}
