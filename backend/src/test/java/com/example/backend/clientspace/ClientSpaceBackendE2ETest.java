package com.example.backend.clientspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AnnonceDossierMatch;
import com.example.backend.entity.ClientAppointmentRequest;
import com.example.backend.entity.ConsentementEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.TaskEntity;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AppointmentRequestStatus;
import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.TaskStatus;
import com.example.backend.repository.AnnonceDossierMatchRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.ClientAppointmentRequestRepository;
import com.example.backend.repository.ClientAuthTokenRepository;
import com.example.backend.repository.ConsentementRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.TaskRepository;
import com.example.backend.service.DocumentService;
import com.example.backend.support.AgencyStates;
import com.example.backend.util.TenantContext;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.utils.OpenSlot;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Espace client : accès par lien, suivi, documents, messages, rendez-vous, extras. */
@BackendE2ETest
class ClientSpaceBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "ORG-CLIENT-SPACE";
    private static final String OTHER = "ORG-CLIENT-SPACE-B";
    private static final String AGENT = "agent-cs";
    private static final String PORTAL = "/api/v1/portal/espace-client";

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private DossierRepository dossiers;
    @Autowired private ClientAuthTokenRepository tokens;
    @Autowired private ClientAppointmentRequestRepository requests;
    @Autowired private TaskRepository tasks;
    @Autowired private AppointmentRepository appointments;
    @Autowired private NotificationRepository notifications;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private ConsentementRepository consents;
    @Autowired private AnnonceDossierMatchRepository matches;
    @Autowired private DocumentService documentService;
    @Autowired private AgencyStates agencyStates;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private com.example.backend.deals.DealConversionService conversion;
    @Autowired private EntityManager em;

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    // ------------------------------------------------------------------ outils

    private <T extends MockHttpServletRequestBuilder> T pro(T b, String org, String... roles) {
        b.header(TENANT_HEADER, org);
        b.with(asUser(org, AGENT, roles.length == 0 ? new String[] {"AGENT"} : roles));
        return b;
    }

    private <T extends MockHttpServletRequestBuilder> T client(T b, String token) {
        b.header(ClientSpaceController.TOKEN_HEADER, token);
        return b;
    }

    private Dossier dossier(String org) {
        TenantContext.setOrgId(org);
        agencyStates.agency(org);
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(org)
                        .withLeadName("Salma Idrissi")
                        .withLeadPhone("+212661000111")
                        .withCaseType("CRM_LEAD_BUY")
                        .withStatus(DossierStatus.NEW)
                        .persist();
        d.setAssignedTo(AGENT);
        d.setLeadEmail("salma@exemple.ma");
        Dossier saved = dossiers.saveAndFlush(d);
        TenantContext.clear();
        return saved;
    }

    private JsonNode json(String body) throws Exception {
        return objectMapper.readTree(body);
    }

    /** Crée un lien « à copier » et rend le jeton (fin de l'adresse). */
    private String link(Dossier d) throws Exception {
        String body =
                mockMvc.perform(
                                pro(post(base(d) + "/client-space/invitations"), d.getOrgId())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content("{\"channel\":\"LINK\"}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.link.active").value(true))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String url = json(body).path("link").path("url").asText();
        assertThat(url).contains("/espace-client/");
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private static String base(Dossier d) {
        return "/api/v1/dossiers/" + d.getId();
    }

    private void grant(Dossier d, ConsentementChannel ch) {
        TenantContext.setOrgId(d.getOrgId());
        testDataBuilder
                .consentementBuilder()
                .withOrgId(d.getOrgId())
                .withDossier(d)
                .withChannel(ch)
                .withConsentType(ConsentementType.TRANSACTIONNEL)
                .withStatus(ConsentementStatus.GRANTED)
                .persist();
        TenantContext.clear();
    }

    private void newSession() {
        em.flush();
        em.clear();
    }

    // ------------------------------------------------------------------ accès

    @Test
    void link_opensTheSpace_onlyWithTheCurrentToken() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);

        // Le jeton n'est gardé qu'en condensé dans la colonne de recherche.
        String stored =
                jdbc.queryForObject(
                        "SELECT token FROM client_auth_token WHERE dossier_id = ? AND revoked_at IS"
                                + " NULL",
                        String.class,
                        d.getId());
        assertThat(stored).isEqualTo(ClientSpaceLinks.hash(token)).doesNotContain(token);

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Salma"))
                .andExpect(jsonPath("$.progress.kind").value("Projet d'achat"))
                .andExpect(jsonPath("$.progress.steps[0].state").value("CURRENT"))
                .andExpect(jsonPath("$.progress.headline").value("Votre demande est bien reçue"));

        mockMvc.perform(pro(get(base(d) + "/client-space"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.lastUsedAt").exists());

        mockMvc.perform(client(get(PORTAL), "inconnu")).andExpect(status().isNotFound());
        mockMvc.perform(get(PORTAL)).andExpect(status().isNotFound());

        // Un nouveau lien retire l'ancien.
        String second = link(d);
        mockMvc.perform(client(get(PORTAL), token)).andExpect(status().isNotFound());
        mockMvc.perform(client(get(PORTAL), second)).andExpect(status().isOk());

        mockMvc.perform(pro(delete(base(d) + "/client-space/link"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.active").value(false));
        mockMvc.perform(client(get(PORTAL), second)).andExpect(status().isNotFound());
    }

    @Test
    void expiredLink_isRefused() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        newSession();
        jdbc.update(
                "UPDATE client_auth_token SET expires_at = ? WHERE dossier_id = ?",
                LocalDateTime.now().minusDays(2),
                d.getId());
        newSession();
        mockMvc.perform(client(get(PORTAL), token)).andExpect(status().isNotFound());
    }

    @Test
    void invitation_byEmail_needsTheClientsAgreement_thenQueuesTheMessage() throws Exception {
        Dossier d = dossier(ORG);

        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"EMAIL\"}"))
                .andExpect(status().isUnprocessableEntity());
        assertThat(tokens.findByOrgIdAndDossierIdOrderByCreatedAtDesc(ORG, d.getId())).isEmpty();

        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"PIGEON\"}"))
                .andExpect(status().isBadRequest());

        // WhatsApp non configuré pour l'agence : refus clair, rien n'est créé.
        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"WHATSAPP\"}"))
                .andExpect(status().isBadRequest());

        grant(d, ConsentementChannel.EMAIL);
        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"EMAIL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.active").value(true))
                .andExpect(jsonPath("$.link.channel").value("EMAIL"));
        assertThat(outbound.findAll())
                .filteredOn(m -> d.getId().equals(m.getDossierId()))
                .singleElement()
                .satisfies(m -> assertThat(m.getTo()).isEqualTo("salma@exemple.ma"));
    }

    // ------------------------------------------------------------------ messages

    @Test
    void messages_goBothWays_storedEncrypted() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/messages"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Bonjour, où en est la recherche ?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].author").value("CLIENT"));
        String raw =
                jdbc.queryForObject(
                        "SELECT encrypted_content FROM client_secure_message WHERE dossier_id = ?",
                        String.class,
                        d.getId());
        assertThat(raw).doesNotContain("recherche");
        assertThat(notifications.findAll())
                .filteredOn(n -> d.getId().equals(n.getDossierId()))
                .singleElement()
                .satisfies(n -> assertThat(n.getRecipient()).isEqualTo(AGENT));

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/messages"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"   \"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(pro(get(base(d) + "/client-space"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(1))
                .andExpect(
                        jsonPath("$.messages[0].body").value("Bonjour, où en est la recherche ?"));

        mockMvc.perform(
                        pro(post(base(d) + "/client-space/messages"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Deux biens à vous montrer samedi.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(0))
                .andExpect(jsonPath("$.messages[1].author").value("AGENT"));

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(
                        jsonPath("$.messages[1].body").value("Deux biens à vous montrer samedi."));
    }

    // ------------------------------------------------------------------ rendez-vous

    @Test
    void appointmentRequest_createsATask_thenTheAgentAccepts() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        LocalDateTime start =
                OpenSlot.in(3, 10);

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/appointment-requests"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"start\":\""
                                                + LocalDateTime.now()
                                                        .minusDays(1)
                                                        .truncatedTo(ChronoUnit.MINUTES)
                                                + "\",\"end\":\""
                                                + LocalDateTime.now()
                                                        .truncatedTo(ChronoUnit.MINUTES)
                                                + "\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/appointment-requests"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"start\":\""
                                                + start
                                                + "\",\"end\":\""
                                                + start.plusHours(1)
                                                + "\",\"notes\":\"Pour signer le mandat de"
                                                + " recherche\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests[0].status").value("PENDING"));

        ClientAppointmentRequest r =
                requests.findByOrgIdAndDossierIdOrderByCreatedAtDesc(ORG, d.getId()).get(0);
        TaskEntity task = tasks.findById(r.getTaskId()).orElseThrow();
        assertThat(task.getAssignedTo()).isEqualTo(AGENT);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);

        mockMvc.perform(
                        pro(
                                        post(
                                                base(d)
                                                        + "/client-space/appointment-requests/"
                                                        + r.getId()
                                                        + "/accept"),
                                        ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"location\":\"Agence, 12 bd Pasteur\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requests[0].status").value("ACCEPTED"));

        newSession();
        ClientAppointmentRequest done = requests.findById(r.getId()).orElseThrow();
        assertThat(done.getStatus()).isEqualTo(AppointmentRequestStatus.ACCEPTED);
        assertThat(tasks.findById(r.getTaskId()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.COMPLETED);
        assertThat(appointments.findById(done.getAppointmentId()).orElseThrow().getStartTime())
                .isEqualTo(start);

        // Rejouer l'acceptation ne crée pas un second rendez-vous.
        mockMvc.perform(
                        pro(
                                post(
                                        base(d)
                                                + "/client-space/appointment-requests/"
                                                + r.getId()
                                                + "/accept"),
                                ORG))
                .andExpect(status().isConflict());

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(jsonPath("$.appointments[0].location").value("Agence, 12 bd Pasteur"));
    }

    private void ask(String token, LocalDateTime start, LocalDateTime end, int expected)
            throws Exception {
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/appointment-requests"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"start\":\"" + start + "\",\"end\":\"" + end + "\"}"))
                .andExpect(status().is(expected));
    }

    /** Le client ne propose que ce que l'agenda de l'agence accepte. */
    @Test
    void appointmentRequest_followsTheAgencyAgendaRules() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        LocalDateTime sunday = OpenSlot.nextSunday();
        LocalDateTime day = OpenSlot.in(3, 10);
        LocalDateTime far = LocalDateTime.now().plusMonths(3).plusDays(8).withHour(10);
        ask(token, sunday, sunday.plusHours(1), 400);
        ask(token, day.withHour(20), day.withHour(21), 400);
        ask(token, day, day.plusHours(5), 400);
        ask(token, far, far.plusHours(1), 400);
        assertThat(requests.findByOrgIdAndDossierIdOrderByCreatedAtDesc(ORG, d.getId())).isEmpty();
        ask(token, day, day.plusHours(1), 200);
    }

    private org.springframework.test.web.servlet.ResultActions book(
            Dossier d, LocalDateTime start) throws Exception {
        return mockMvc.perform(
                pro(post("/api/v1/appointments"), ORG)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                "{\"dossierId\":"
                                        + d.getId()
                                        + ",\"startTime\":\""
                                        + start
                                        + "\",\"endTime\":\""
                                        + start.plusHours(1)
                                        + "\",\"status\":\"SCHEDULED\"}"));
    }

    @Test
    void lostDossier_dropsItsAppointmentsRequestsAndTasks() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        LocalDateTime start = OpenSlot.in(3, 10);
        book(d, start).andExpect(status().isCreated());
        ask(token, OpenSlot.in(4, 11), OpenSlot.in(4, 12), 200);

        mockMvc.perform(
                        pro(patch(base(d) + "/status"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"statusCode\":\"CRM_CLOSED_LOST\",\"lossReason\":"
                                                + "\"PRICE_TOO_HIGH\"}"))
                .andExpect(status().isOk());
        newSession();

        assertThat(appointments.findByDossier_Id(d.getId()))
                .hasSize(1)
                .allMatch(
                        a ->
                                a.getStatus()
                                        == com.example.backend.entity.enums.AppointmentStatus
                                                .CANCELLED);
        ClientAppointmentRequest r =
                requests.findByOrgIdAndDossierIdOrderByCreatedAtDesc(ORG, d.getId()).get(0);
        assertThat(r.getStatus()).isEqualTo(AppointmentRequestStatus.DECLINED);
        assertThat(tasks.findById(r.getTaskId()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.CANCELLED);

        // Plus rien ne se planifie sur ce dossier, ni par le client ni par l'agence.
        ask(token, OpenSlot.in(5, 11), OpenSlot.in(5, 12), 409);
        book(d, OpenSlot.in(5, 14)).andExpect(status().isConflict());
    }

    @Test
    void cancelledVisit_isNoLongerAnnouncedToTheClient() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        long id =
                json(
                                book(d, OpenSlot.in(3, 10))
                                        .andExpect(status().isCreated())
                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString())
                        .path("id")
                        .asLong();
        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(jsonPath("$.progress.headline").value("Une visite est prévue"));
        mockMvc.perform(
                        pro(put("/api/v1/appointments/" + id), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk());
        newSession();
        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(
                        jsonPath("$.progress.headline")
                                .value("Votre conseiller organise vos visites"));
    }

    @Test
    void aRentalMandate_speaksOfTenants_notBuyers() {
        var open = com.example.backend.workflow.DossierWorkflow.Stage.OPEN;
        var step = com.example.backend.workflow.DossierWorkflow.FunnelStep.QUALIFICATION;
        assertThat(ClientSpaceService.headline("CRM_LISTED", open, step, true, true))
                .isEqualTo("Votre bien est proposé aux locataires");
        assertThat(ClientSpaceService.headline("CRM_LISTED", open, step, true, false))
                .isEqualTo("Votre bien est proposé aux acquéreurs");
        assertThat(ClientSpaceService.headline("CRM_COMPROMISE_SIGNED", open, step, true, true))
                .isEqualTo("Bail en cours de signature");
    }

    @Test
    void appointmentRequest_canBeCancelledByTheClient_orDeclinedByTheAgent() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        LocalDateTime start =
                OpenSlot.in(5, 15);
        String slot = "{\"start\":\"" + start + "\",\"end\":\"" + start.plusMinutes(45) + "\"}";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(
                            client(post("/api/v1/portal/espace-client/appointment-requests"), token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(slot))
                    .andExpect(status().isOk());
        }
        List<ClientAppointmentRequest> list =
                requests.findByOrgIdAndDossierIdOrderByCreatedAtDesc(ORG, d.getId());
        ClientAppointmentRequest first = list.get(0);
        ClientAppointmentRequest second = list.get(1);

        mockMvc.perform(
                        client(
                                post(
                                        "/api/v1/portal/espace-client/appointment-requests/"
                                                + first.getId()
                                                + "/cancel"),
                                token))
                .andExpect(status().isOk());
        assertThat(tasks.findById(first.getTaskId()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.CANCELLED);

        mockMvc.perform(
                        pro(
                                        post(
                                                base(d)
                                                        + "/client-space/appointment-requests/"
                                                        + second.getId()
                                                        + "/decline"),
                                        ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"message\":\"Je suis en visite ce jour-là.\"}"))
                .andExpect(status().isOk());
        newSession();
        assertThat(requests.findById(first.getId()).orElseThrow().getStatus())
                .isEqualTo(AppointmentRequestStatus.CANCELLED);
        assertThat(requests.findById(second.getId()).orElseThrow().getAgentResponse())
                .isEqualTo("Je suis en visite ce jour-là.");

        // Un lien d'une autre agence ne touche pas ces demandes.
        mockMvc.perform(
                        pro(
                                post(
                                        base(d)
                                                + "/client-space/appointment-requests/"
                                                + second.getId()
                                                + "/decline"),
                                OTHER))
                .andExpect(status().isNotFound());
    }

    @Test
    void agentOpeningTheThread_marksClientMessagesRead() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/messages"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Merci !\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(pro(post(base(d) + "/client-space/messages/read"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(0));
    }

    // ------------------------------------------------------------------ documents

    @Test
    void documents_areVisibleOnlyOnceShared() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        TenantContext.setOrgId(ORG);
        Long docId =
                documentService
                        .storeGenerated(
                                d.getId(),
                                "offre.pdf",
                                "contenu".getBytes(StandardCharsets.UTF_8),
                                "application/pdf",
                                "OFFER")
                        .getId();
        TenantContext.clear();

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(jsonPath("$.documents.length()").value(0));
        mockMvc.perform(client(get("/api/v1/portal/espace-client/documents/" + docId), token))
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        pro(patch("/api/v1/documents/" + docId + "/client-sharing"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        pro(patch("/api/v1/documents/" + docId + "/client-sharing"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"shared\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sharedWithClient").value(true));

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(jsonPath("$.documents[0].name").value("offre.pdf"));
        mockMvc.perform(client(get("/api/v1/portal/espace-client/documents/" + docId), token))
                .andExpect(status().isOk())
                .andExpect(content().bytes("contenu".getBytes(StandardCharsets.UTF_8)));

        // Le lien d'un autre dossier n'ouvre pas ce document.
        Dossier other = dossier(ORG);
        String otherToken = link(other);
        mockMvc.perform(client(get("/api/v1/portal/espace-client/documents/" + docId), otherToken))
                .andExpect(status().isNotFound());

        // Une autre agence ne peut pas partager ce document.
        newSession();
        mockMvc.perform(
                        pro(patch("/api/v1/documents/" + docId + "/client-sharing"), OTHER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"shared\":false}"))
                .andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ extras

    @Test
    void recommendations_showPublishedMatches_andCarryTheClientsInterest() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);
        TenantContext.setOrgId(ORG);
        Annonce published =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Malabata")
                        .withCity("Tanger")
                        .withPrice(new BigDecimal("1200000"))
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();
        Annonce draft =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Brouillon")
                        .withStatus(AnnonceStatus.DRAFT)
                        .persist();
        for (Annonce a : List.of(published, draft)) {
            AnnonceDossierMatch m = new AnnonceDossierMatch();
            m.setOrgId(ORG);
            m.setAnnonceId(a.getId());
            m.setDossierId(d.getId());
            m.setScore(82);
            m.setReasons(List.of("Budget respecté"));
            m.setStatus(AnnonceDossierMatch.STATUS_NEW);
            matches.save(m);
        }
        TenantContext.clear();
        newSession();

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(jsonPath("$.recommendations.length()").value(1))
                .andExpect(
                        jsonPath("$.recommendations[0].listing.title")
                                .value("Appartement Malabata"));

        mockMvc.perform(
                        client(
                                        post(
                                                "/api/v1/portal/espace-client/recommendations/"
                                                        + draft.getId()
                                                        + "/interest"),
                                        token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"interested\":true}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        client(
                                        post(
                                                "/api/v1/portal/espace-client/recommendations/"
                                                        + published.getId()
                                                        + "/interest"),
                                        token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"interested\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommendations[0].interest").value("INTERESTED"));
        assertThat(matches.findByOrgIdAndDossierIdAndAnnonceId(ORG, d.getId(), published.getId()))
                .get()
                .satisfies(m -> assertThat(m.getReplyIntent()).isEqualTo("INTERESSE"));
    }

    @Test
    void survey_isAskedByTheAgent_answeredOnce() throws Exception {
        Dossier d = dossier(ORG);
        mockMvc.perform(pro(post(base(d) + "/client-space/surveys"), ORG))
                .andExpect(status().isConflict());

        String token = link(d);
        mockMvc.perform(pro(post(base(d) + "/client-space/surveys"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.surveys[0].completedAt").doesNotExist());
        mockMvc.perform(pro(post(base(d) + "/client-space/surveys"), ORG))
                .andExpect(status().isConflict());

        String view =
                mockMvc.perform(client(get(PORTAL), token))
                        .andExpect(jsonPath("$.surveys.length()").value(1))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long surveyId = json(view).path("surveys").get(0).path("id").asLong();

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/surveys/" + surveyId), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"overall\":7}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/surveys/" + surveyId), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"overall\":5,\"communication\":4,\"comments\":\"Très"
                                                + " réactif\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.surveys.length()").value(0));
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/surveys/" + surveyId), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"overall\":1}"))
                .andExpect(status().isConflict());

        mockMvc.perform(pro(get(base(d) + "/client-space"), ORG))
                .andExpect(jsonPath("$.surveys[0].overall").value(5))
                .andExpect(jsonPath("$.surveys[0].comments").value("Très réactif"));
    }

    @Test
    void consents_areGivenAndWithdrawnByTheClient_withProof() throws Exception {
        Dossier d = dossier(ORG);
        String token = link(d);

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/consents"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"channel\":\"EMAIL\",\"type\":\"MARKETING\",\"granted\":true}"))
                .andExpect(status().isOk());
        ConsentementEntity granted =
                consents.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                                d.getId(), ConsentementChannel.EMAIL, ConsentementType.MARKETING)
                        .get(0);
        assertThat(granted.getStatus()).isEqualTo(ConsentementStatus.GRANTED);
        assertThat(granted.getMeta())
                .containsEntry("source", "CLIENT_LINK")
                .containsKey("ipAddress");

        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/consents"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"channel\":\"EMAIL\",\"type\":\"MARKETING\",\"granted\":false}"))
                .andExpect(status().isOk());
        newSession();
        assertThat(
                        consents.findByDossierIdAndChannelAndConsentTypeOrderByUpdatedAtDesc(
                                        d.getId(),
                                        ConsentementChannel.EMAIL,
                                        ConsentementType.MARKETING)
                                .get(0)
                                .getStatus())
                .isEqualTo(ConsentementStatus.REVOKED);

        // Un canal sans coordonnée ou un usage interne ne se règle pas ici.
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/consents"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"channel\":\"POSTAL_MAIL\",\"type\":\"MARKETING\",\"granted\":true}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(
                        client(post("/api/v1/portal/espace-client/consents"), token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        "{\"channel\":\"EMAIL\",\"type\":\"PROFILING\",\"granted\":true}"))
                .andExpect(status().isBadRequest());
    }

    // ------------------------------------------------------------------ par personne

    private long contactOf(Dossier d) throws Exception {
        return json(mockMvc.perform(pro(get(base(d) + "/deal"), ORG, "ADMIN"))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString())
                .at("/contact/id")
                .asLong();
    }

    private void samePerson(Dossier d, long contactId) throws Exception {
        mockMvc.perform(
                        pro(put(base(d) + "/deal/contact"), ORG, "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"contactId\":" + contactId + "}"))
                .andExpect(status().isOk());
        newSession();
    }

    private Dossier qualified() {
        Dossier d = dossier(ORG);
        conversion.sync(d, "CRM_QUALIFIED");
        newSession();
        return dossiers.findById(d.getId()).orElseThrow();
    }

    @Test
    void aLinkOpensTheDossiersOfItsPerson_andNoOther() throws Exception {
        Dossier first = qualified();
        Dossier second = qualified();
        Dossier stranger = qualified();
        samePerson(second, contactOf(first));
        String token = link(first);
        newSession();

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiers.length()").value(2));
        mockMvc.perform(
                        client(post(PORTAL + "/messages"), token)
                                .header("X-Client-Dossier", second.getId())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Pour le second dossier\"}"))
                .andExpect(status().isOk());
        newSession();
        mockMvc.perform(pro(get(base(second) + "/client-space"), ORG))
                .andExpect(jsonPath("$.link.active").value(true))
                .andExpect(jsonPath("$.messages.length()").value(1));
        mockMvc.perform(pro(get(base(first) + "/client-space"), ORG))
                .andExpect(jsonPath("$.messages.length()").value(0));
        mockMvc.perform(client(get(PORTAL), token).header("X-Client-Dossier", stranger.getId()))
                .andExpect(status().isNotFound());

        // Accès retiré depuis le second dossier : le lien du premier ne marche plus non plus.
        mockMvc.perform(pro(delete(base(second) + "/client-space/link"), ORG))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.link.active").value(false));
        newSession();
        mockMvc.perform(client(get(PORTAL), token)).andExpect(status().isNotFound());
    }

    @Test
    void changingThePerson_neverOpensHerDossiersToAnOldLink() throws Exception {
        Dossier known = qualified();
        Dossier mistaken = qualified();
        String token = link(mistaken);
        samePerson(mistaken, contactOf(known));

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiers.length()").value(0));
        mockMvc.perform(client(get(PORTAL), token).header("X-Client-Dossier", known.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aRestrictedAgent_getsALinkLimitedToHisDossier() throws Exception {
        Dossier mine = qualified();
        Dossier colleague = qualified();
        samePerson(colleague, contactOf(mine));
        Dossier other = dossiers.findById(colleague.getId()).orElseThrow();
        other.setAssignedTo("agent-autre");
        dossiers.saveAndFlush(other);
        mockMvc.perform(
                        pro(put("/api/v1/team/settings"), ORG, "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":true}"))
                .andExpect(status().isOk());
        newSession();

        String token = link(mine);
        // Remis tout de suite : le réglage reste en mémoire pour les tests suivants.
        mockMvc.perform(
                        pro(put("/api/v1/team/settings"), ORG, "ADMIN")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"restrictAgentsToOwnDossiers\":false}"))
                .andExpect(status().isOk());
        newSession();
        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dossiers.length()").value(0));
        mockMvc.perform(client(get(PORTAL), token).header("X-Client-Dossier", colleague.getId()))
                .andExpect(status().isNotFound());
    }

    private long party(Dossier d, String role, String first) throws Exception {
        String body =
                mockMvc.perform(
                                pro(post("/api/v1/parties-prenantes"), ORG, "ADMIN")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                "{\"dossierId\":%d,\"role\":\"%s\",\"firstName\":\"%s\",\"lastName\":\"Idrissi\",\"phone\":\"+212661000222\"}"
                                                        .formatted(d.getId(), role, first)))
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        newSession();
        return json(body).get("id").asLong();
    }

    @Test
    void aCoHolder_readsTheDossierWithHisOwnLink_andNothingPrivate() throws Exception {
        Dossier d = qualified();
        long partyId = party(d, "BUYER", "Karim");
        party(d, "SELLER", "Vendeur");
        String main = link(d);
        mockMvc.perform(
                        client(post(PORTAL + "/messages"), main)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"body\":\"Entre nous\"}"))
                .andExpect(status().isOk());

        // Le vendeur n'est pas du côté du client : il n'est pas proposé.
        String before =
                mockMvc.perform(pro(get(base(d) + "/client-space"), ORG))
                        .andExpect(jsonPath("$.coHolders.length()").value(1))
                        .andExpect(jsonPath("$.coHolders[0].url").doesNotExist())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        long contact = json(before).at("/coHolders/0/contactId").asLong();
        String url = base(d) + "/client-space/co-holders/" + contact + "/link";
        mockMvc.perform(pro(post(base(d) + "/client-space/co-holders/999999/link"), ORG))
                .andExpect(status().isNotFound());
        String token =
                json(mockMvc.perform(pro(post(url), ORG))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.link.active").value(true))
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                        .at("/coHolders/0/url")
                        .asText()
                        .replaceAll(".*/", "");
        newSession();

        mockMvc.perform(client(get(PORTAL), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Karim"))
                .andExpect(jsonPath("$.coHolder").value(true))
                .andExpect(jsonPath("$.messages.length()").value(0))
                .andExpect(jsonPath("$.consents.length()").value(0))
                .andExpect(jsonPath("$.accounts.length()").value(0));
        for (String action : new String[] {"/messages", "/consents"}) {
            mockMvc.perform(
                            client(post(PORTAL + action), token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(
                                            "{\"body\":\"x\",\"channel\":\"EMAIL\",\"type\":\"MARKETING\",\"granted\":true}"))
                    .andExpect(status().isForbidden());
        }

        // Le lien du client et celui du cotitulaire vivent chacun leur vie.
        mockMvc.perform(pro(delete(url), ORG)).andExpect(status().isOk());
        newSession();
        mockMvc.perform(client(get(PORTAL), token)).andExpect(status().isNotFound());
        mockMvc.perform(client(get(PORTAL), main))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coHolder").value(false));

        // Personne retirée du dossier : son nouveau lien ne marche plus.
        String again =
                json(mockMvc.perform(pro(post(url), ORG))
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                        .at("/coHolders/0/url")
                        .asText()
                        .replaceAll(".*/", "");
        newSession();
        mockMvc.perform(client(get(PORTAL), again)).andExpect(status().isOk());
        mockMvc.perform(pro(delete("/api/v1/parties-prenantes/" + partyId), ORG, "ADMIN"))
                .andExpect(status().is2xxSuccessful());
        newSession();
        mockMvc.perform(client(get(PORTAL), again)).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------------ droits

    @Test
    void agencySide_isClosedToOtherAgencies_owners_andReadOnlySubscriptions() throws Exception {
        Dossier d = dossier(ORG);
        newSession();

        mockMvc.perform(pro(get(base(d) + "/client-space"), OTHER))
                .andExpect(status().isNotFound());
        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), OTHER)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"LINK\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(pro(get(base(d) + "/client-space"), ORG, "OWNER"))
                .andExpect(status().isForbidden());

        agencyStates.readOnly(ORG);
        mockMvc.perform(
                        pro(post(base(d) + "/client-space/invitations"), ORG)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"channel\":\"LINK\"}"))
                .andExpect(status().isPaymentRequired());
        mockMvc.perform(pro(get(base(d) + "/client-space"), ORG)).andExpect(status().isOk());
        // Pas de module : l'espace client fait partie du suivi du dossier.
    }
}
