package com.example.backend.visits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.backend.annotation.BackendE2ETest;
import com.example.backend.annotation.BaseBackendE2ETest;
import com.example.backend.dto.AppointmentUpdateRequest;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.OrganizationSettings;
import com.example.backend.entity.OutboundMessageEntity;
import com.example.backend.entity.WhatsAppProviderConfig;
import com.example.backend.entity.enums.AnnonceStatus;
import com.example.backend.entity.enums.AnnonceType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.MessageChannel;
import com.example.backend.integrations.WhatsAppTemplateCatalog;
import com.example.backend.mandate.OrgScope;
import com.example.backend.repository.AnnonceRepository;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.NotificationRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.repository.OrganizationSettingsRepository;
import com.example.backend.repository.OutboundMessageRepository;
import com.example.backend.repository.WhatsAppProviderConfigRepository;
import com.example.backend.service.AppointmentService;
import com.example.backend.utils.BackendE2ETestDataBuilder;
import com.example.backend.visits.VisitBookingService.Availability;
import com.example.backend.visits.VisitBookingService.BookingRequest;
import com.example.backend.visits.VisitBookingService.BookingView;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réservation de visites en ligne (phase 4). Heure figée à un lundi 8 h ; sans Keycloak, l'équipe
 * est celle vue dans les dossiers de l'agence. La confirmation « après validation » ne part pas
 * dans la transaction annulée du test : on l'appelle directement.
 */
@BackendE2ETest
class VisitBookingBackendE2ETest extends BaseBackendE2ETest {

    private static final String ORG = "visites-agence";
    private static final LocalDateTime NOW =
            LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(8, 0);

    @Autowired private BackendE2ETestDataBuilder testDataBuilder;
    @Autowired private OrganizationRepository organizations;
    @Autowired private OrganizationSettingsRepository settings;
    @Autowired private DossierRepository dossiers;
    @Autowired private AnnonceRepository annonces;
    @Autowired private AppointmentRepository appointments;
    @Autowired private OutboundMessageRepository outbound;
    @Autowired private NotificationRepository notifications;
    @Autowired private VisitBookingRepository bookings;
    @Autowired private VisitBookingService visits;
    @Autowired private VisitConfirmationService confirmations;
    @Autowired private OrgScope orgScope;
    @Autowired private WhatsAppProviderConfigRepository whatsAppConfigs;
    @Autowired private com.example.backend.support.WhatsAppTemplates approvedTemplates;
    @Autowired private AppointmentService appointmentService;

    @BeforeEach
    void agency() {
        OrganizationEntity o = new OrganizationEntity();
        o.setOrgId(ORG);
        o.setOrgType(OrganizationEntity.TYPE_AGENCY);
        o.setDisplayName("Agence Iberia");
        o.setVerified(true);
        organizations.save(o);
    }

    /** Lundi et mardi, 10 h – 12 h, visites d'une heure, 3 h de prévenance, 8 jours. */
    private void open() {
        OrganizationSettings s = new OrganizationSettings();
        s.setOrgId(ORG);
        Map<String, Object> map = new HashMap<>();
        map.put(
                "visits",
                Map.of(
                        "enabled",
                        true,
                        "days",
                        List.of(1, 2),
                        "start",
                        "10:00",
                        "end",
                        "12:00",
                        "slotMinutes",
                        60,
                        "minNoticeHours",
                        3,
                        "horizonDays",
                        8));
        s.setSettings(map);
        settings.save(s);
    }

    /** Un agent de l'équipe (vu par un dossier qui lui est attribué). */
    private void member(String agent) {
        Dossier d =
                testDataBuilder
                        .dossierBuilder()
                        .withOrgId(ORG)
                        .withLeadName("Ancien " + agent)
                        .persist();
        orgScope.run(
                ORG,
                () -> {
                    Dossier x = dossiers.findById(d.getId()).orElseThrow();
                    x.setAssignedTo(agent);
                    x.setAssignedToName(agent.toUpperCase());
                    dossiers.save(x);
                });
    }

    private Annonce annonce(String publisher) {
        Annonce a =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId(ORG)
                        .withTitle("Appartement Iberia")
                        .withType(AnnonceType.SALE)
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .withCity("Tanger")
                        .persist();
        orgScope.run(
                ORG,
                () -> {
                    Annonce x = annonces.findById(a.getId()).orElseThrow();
                    x.setCreatedBy(publisher);
                    x.setAddress("12 rue de Fès");
                    annonces.save(x);
                });
        return a;
    }

    private BookingRequest request(String start, String phone) {
        return new BookingRequest(
                start, "Yasmine Bennani", phone, "yasmine@example.ma", true, "fr");
    }

    private String at(int dayOffset, int hour) {
        return NOW.toLocalDate().plusDays(dayOffset).atTime(hour, 0).toString();
    }

    private List<String> times(Availability a, int dayOffset) {
        LocalDate day = NOW.toLocalDate().plusDays(dayOffset);
        return a.days().stream()
                .filter(d -> d.date().equals(day))
                .findFirst()
                .map(VisitBookingService.SlotDay::times)
                .orElse(List.of());
    }

    @Test
    void closedUntilTheAgencyOpensItsVisitHours() {
        member("agent-a");
        Annonce a = annonce("agent-a");

        assertThat(visits.availability(a.getId(), NOW).enabled()).isFalse();
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        request(at(1, 10), "0611223344"),
                                        null,
                                        null,
                                        NOW))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("VISITS_UNAVAILABLE");
    }

    @Test
    void slotsRespectNoticeDaysAndAgendas() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        // L'agent est déjà pris mardi à 10 h.
        Dossier other =
                testDataBuilder.dossierBuilder().withOrgId(ORG).withLeadName("Autre").persist();
        orgScope.run(
                ORG,
                () -> {
                    AppointmentEntity rdv = new AppointmentEntity();
                    rdv.setOrgId(ORG);
                    rdv.setDossier(dossiers.findById(other.getId()).orElseThrow());
                    rdv.setStartTime(NOW.plusDays(1).withHour(10).withMinute(30));
                    rdv.setEndTime(NOW.plusDays(1).withHour(11).withMinute(0));
                    rdv.setAssignedTo("agent-a");
                    rdv.setStatus(AppointmentStatus.SCHEDULED);
                    rdv.setCreatedAt(NOW);
                    rdv.setUpdatedAt(NOW);
                    appointments.save(rdv);
                });

        Availability av = visits.availability(a.getId(), NOW);

        assertThat(av.enabled()).isTrue();
        assertThat(av.slotMinutes()).isEqualTo(60);
        // Lundi : 10 h est à moins de 3 h ; 11 h reste.
        assertThat(times(av, 0)).containsExactly("11:00");
        // Mardi : 10 h chevauche le rendez-vous de 10 h 30.
        assertThat(times(av, 1)).containsExactly("11:00");
        // Mercredi à dimanche fermés ; lundi suivant ouvert.
        assertThat(times(av, 2)).isEmpty();
        assertThat(av.days()).hasSize(3);
    }

    @Autowired
    private com.example.backend.integrations.connections.IntegrationConnectionRepository
            calendarConnections;

    @Autowired private com.example.backend.calendar.CalendarBusyBlockRepository calendarBusy;

    @Test
    void aBusyTimeFromTheAgentsGoogleOrOutlookCalendarIsNotOffered() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        orgScope.run(
                ORG,
                () -> {
                    var c =
                            calendarConnections.save(
                                    com.example.backend.integrations.connections
                                            .IntegrationConnection.forUser(
                                                    ORG,
                                                    "agent-a",
                                                    com.example.backend.integrations.connections
                                                            .IntegrationProvider.GOOGLE,
                                                    com.example.backend.integrations.connections
                                                            .IntegrationProduct.CALENDAR,
                                                    "agent-a@gmail.test"));
                    // Rendez-vous personnel mardi 11 h – 11 h 30.
                    var b = new com.example.backend.calendar.CalendarBusyBlock();
                    b.setOrgId(ORG);
                    b.setConnectionId(c.getId());
                    b.setUserId("agent-a");
                    b.setStartAt(NOW.plusDays(1).withHour(11));
                    b.setEndAt(NOW.plusDays(1).withHour(11).withMinute(30));
                    b.setCreatedAt(NOW);
                    b.setUpdatedAt(NOW);
                    calendarBusy.save(b);
                });

        Availability av = visits.availability(a.getId(), NOW);
        assertThat(times(av, 1)).containsExactly("10:00");
    }

    @Test
    void bookingCreatesTheLeadTheAppointmentAndTakesTheSlot() {
        open();
        member("agent-a");
        member("agent-b");
        Annonce a = annonce("agent-b");

        BookingView v =
                visits.book(
                        a.getId(),
                        request(at(1, 10), "06 11 22 33 44"),
                        "196.200.1.2",
                        "test",
                        NOW);

        assertThat(v.status()).isEqualTo("BOOKED");
        assertThat(v.cancellable()).isTrue();
        assertThat(v.address()).isEqualTo("12 rue de Fès");
        assertThat(v.agency()).isEqualTo("Agence Iberia");
        assertThat(v.phone()).doesNotContain("223344");
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();
        // L'agent de l'annonce fait la visite.
        assertThat(b.getAgentId()).isEqualTo("agent-b");
        assertThat(b.getPhone()).isEqualTo("+212611223344");

        orgScope.run(
                ORG,
                () -> {
                    Dossier d = dossiers.findById(b.getDossierId()).orElseThrow();
                    assertThat(d.getAssignedTo()).isEqualTo("agent-b");
                    assertThat(d.getAnnonceId()).isEqualTo(a.getId());
                    assertThat(d.getLeadSource()).isEqualTo("PORTAIL");
                    assertThat(d.getNotes()).contains("Visite réservée en ligne");
                    AppointmentEntity rdv =
                            appointments.findById(b.getAppointmentId()).orElseThrow();
                    assertThat(rdv.getAssignedTo()).isEqualTo("agent-b");
                    assertThat(rdv.getStartTime()).isEqualTo(NOW.plusDays(1).withHour(10));
                    assertThat(rdv.getEndTime()).isEqualTo(NOW.plusDays(1).withHour(11));
                    assertThat(rdv.getLocation()).isEqualTo("12 rue de Fès, Tanger");
                });

        // agent-a reste libre mardi 10 h ; un second visiteur l'obtient.
        assertThat(times(visits.availability(a.getId(), NOW), 1)).contains("10:00");
        BookingView second =
                visits.book(a.getId(), request(at(1, 10), "0622334455"), null, null, NOW);
        assertThat(bookings.findByToken(second.token()).orElseThrow().getAgentId())
                .isEqualTo("agent-a");
        // Plus personne : le créneau disparaît et une troisième réservation est refusée.
        assertThat(times(visits.availability(a.getId(), NOW), 1)).doesNotContain("10:00");
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        request(at(1, 10), "0633445566"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("SLOT_TAKEN");
    }

    @Test
    void guardsConsentDuplicatesAndVolume() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");

        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        new BookingRequest(
                                                at(1, 10), "Y", "0611223344", null, false, "fr"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("CONSENT_REQUIRED");
        assertThatThrownBy(() -> visits.book(a.getId(), request(at(1, 10), "12"), null, null, NOW))
                .hasMessageContaining("PHONE_INVALID");
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        request(at(1, 10) + ":xx", "0611223344"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("SLOT_INVALID");
        // Heure hors des créneaux proposés.
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        request(at(1, 15), "0611223344"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("SLOT_TAKEN");

        visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        a.getId(),
                                        request(at(1, 11), "0611223344"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("ALREADY_BOOKED");

        Annonce b = annonce("agent-a");
        Annonce c = annonce("agent-a");
        Annonce d = annonce("agent-a");
        visits.book(b.getId(), request(at(1, 11), "0611223344"), null, null, NOW);
        visits.book(c.getId(), request(at(7, 10), "0611223344"), null, null, NOW);
        assertThatThrownBy(
                        () ->
                                visits.book(
                                        d.getId(),
                                        request(at(7, 11), "0611223344"),
                                        null,
                                        null,
                                        NOW))
                .hasMessageContaining("TOO_MANY_BOOKINGS");
    }

    @Test
    void visitorCancelsFromTheLinkAndTheSlotComesBack() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView v = visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        assertThat(times(visits.availability(a.getId(), NOW), 1)).doesNotContain("10:00");

        BookingView cancelled = visits.cancel(v.token(), NOW);

        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.cancellable()).isFalse();
        assertThat(cancelled.address()).isNull();
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();
        assertThat(b.getSlotKey()).isNull();
        orgScope.run(
                ORG,
                () ->
                        assertThat(
                                        appointments
                                                .findById(b.getAppointmentId())
                                                .orElseThrow()
                                                .getStatus())
                                .isEqualTo(AppointmentStatus.CANCELLED));
        assertThat(times(visits.availability(a.getId(), NOW), 1)).contains("10:00");
        assertThatThrownBy(() -> visits.cancel(v.token(), NOW))
                .hasMessageContaining("NOT_CANCELLABLE");
        // La même heure peut être reprise.
        visits.book(a.getId(), request(at(1, 10), "0622334455"), null, null, NOW);
    }

    @Test
    void agencyCancellationShowsOnTheLinkAndPastVisitsAreLocked() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView v = visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();

        assertThat(visits.status(b, NOW.plusDays(2))).isEqualTo("PAST");
        assertThatThrownBy(() -> visits.cancel(v.token(), NOW.plusDays(2)))
                .hasMessageContaining("NOT_CANCELLABLE");

        // L'agence annule le rendez-vous depuis l'agenda (même chemin que l'API).
        cancelFromTheAgenda(b.getAppointmentId());
        VisitBookingEntity after = bookings.findById(b.getId()).orElseThrow();
        assertThat(visits.status(after, NOW)).isEqualTo("CANCELLED");
        assertThat(after.getStatus()).isEqualTo(VisitBookingEntity.CANCELLED);
        assertThat(after.getSlotKey()).as("créneau libéré").isNull();
    }

    @Test
    void slotCancelledByTheAgencyCanBeBookedAgain_evenByTheSameVisitor() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView first =
                visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        VisitBookingEntity b = bookings.findByToken(first.token()).orElseThrow();

        cancelFromTheAgenda(b.getAppointmentId());

        BookingView again =
                visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        assertThat(again.token()).isNotEqualTo(first.token());
        assertThat(bookings.findByToken(again.token()).orElseThrow().getSlotKey()).isNotNull();
    }

    @Test
    void deletingTheAppointmentReleasesTheSlot() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView v = visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();

        asManager(() -> appointmentService.delete(b.getAppointmentId()));

        assertThat(bookings.findById(b.getId()).orElseThrow().getSlotKey()).isNull();
    }

    private void cancelFromTheAgenda(Long appointmentId) {
        AppointmentUpdateRequest cancel = new AppointmentUpdateRequest();
        cancel.setStatus(AppointmentStatus.CANCELLED);
        asManager(() -> appointmentService.update(appointmentId, cancel));
    }

    private void whatsApp() {
        WhatsAppProviderConfig c = new WhatsAppProviderConfig();
        c.setOrgId(ORG);
        c.setPhoneNumberId("wa-" + ORG);
        c.setApiKeyEncrypted("k");
        c.setApiSecretEncrypted("s");
        c.setWebhookSecretEncrypted("w");
        c.setEnabled(true);
        whatsAppConfigs.save(c);
        approvedTemplates.approve(ORG, VisitConfirmationService.TEMPLATE);
    }

    /** Un envoi doit remplir exactement les variables du modèle fourni dans sa langue. */
    private static void fillsTheTemplate(OutboundMessageEntity m) {
        Object language = m.getPayloadJson().get("language");
        List<?> components = (List<?>) m.getPayloadJson().get("components");
        assertThat((List<?>) ((Map<?, ?>) components.get(0)).get("parameters"))
                .hasSameSizeAs(
                        WhatsAppTemplateCatalog.versions(m.getTemplateCode()).stream()
                                .filter(e -> e.language().equals(language))
                                .findFirst()
                                .orElseThrow()
                                .fields());
    }

    @Test
    void whatsAppConfirmationFillsTheTemplateInTheVisitorsLanguage() {
        open();
        member("agent-a");
        whatsApp();
        Annonce a = annonce("agent-a");
        int hour = 10;
        for (String lang : List.of("fr", "ar")) {
            BookingView v =
                    visits.book(
                            a.getId(),
                            new BookingRequest(
                                    at(1, hour),
                                    "Yasmine Bennani",
                                    "06112233" + hour,
                                    null,
                                    true,
                                    lang),
                            null,
                            null,
                            NOW);
            VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();
            assertThat(orgScope.as(ORG, () -> confirmations.confirm(b.getId()))).isNull();
            List<OutboundMessageEntity> sent =
                    orgScope.as(ORG, () -> outbound.findByDossierId(b.getDossierId()));
            assertThat(sent).hasSize(1);
            assertThat(sent.get(0).getChannel()).isEqualTo(MessageChannel.WHATSAPP);
            assertThat(sent.get(0).getPayloadJson()).containsEntry("language", lang);
            fillsTheTemplate(sent.get(0));
            hour++;
        }
    }

    @Test
    void confirmationGoesByEmailWithTheManageLinkWhenWhatsAppIsNotSetUp() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView v = visits.book(a.getId(), request(at(1, 10), "0611223344"), null, null, NOW);
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();

        String issue = orgScope.as(ORG, () -> confirmations.confirm(b.getId()));

        assertThat(issue).isNull();
        List<OutboundMessageEntity> sent =
                orgScope.as(
                        ORG,
                        () ->
                                outbound.findAll().stream()
                                        .filter(m -> b.getDossierId().equals(m.getDossierId()))
                                        .toList());
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).getChannel()).isEqualTo(MessageChannel.EMAIL);
        assertThat(sent.get(0).getTo()).isEqualTo("yasmine@example.ma");
        assertThat(String.valueOf(sent.get(0).getPayloadJson()))
                .contains("/visite/" + v.token())
                .contains("Appartement Iberia")
                .contains("Agence Iberia");
        // L'agent de la visite est prévenu, avec le lien vers le dossier.
        assertThat(notifications.findAll())
                .anySatisfy(
                        n -> {
                            assertThat(n.getRecipient()).isEqualTo("agent-a");
                            assertThat(n.getSubject()).isEqualTo("Visite réservée en ligne");
                            assertThat(n.getActionUrl())
                                    .isEqualTo("/pro/dossiers/" + b.getDossierId());
                        });
    }

    @Test
    void confirmationWithoutAnyChannelIsRecorded() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        BookingView v =
                visits.book(
                        a.getId(),
                        new BookingRequest(at(1, 10), "Karim", "0611223344", null, true, "ar"),
                        null,
                        null,
                        NOW);
        VisitBookingEntity b = bookings.findByToken(v.token()).orElseThrow();

        assertThat(orgScope.as(ORG, () -> confirmations.confirm(b.getId())))
                .isEqualTo(VisitConfirmationService.NO_CHANNEL);
        assertThat(bookings.findById(b.getId()).orElseThrow().getConfirmationIssue())
                .isEqualTo(VisitConfirmationService.NO_CHANNEL);
        assertThat(b.getLang()).isEqualTo("ar");
    }

    @Test
    void theCityIsWrittenOnce_andNoConfirmationIsPromisedWithoutAChannel() {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");
        orgScope.run(
                ORG,
                () -> {
                    Annonce x = annonces.findById(a.getId()).orElseThrow();
                    x.setAddress("Malabata, Tanger");
                    annonces.save(x);
                });
        var v = visits.book(a.getId(), request(at(1, 10), "0611223399"), null, null, NOW);
        assertThat(v.address()).isEqualTo("Malabata");
        assertThat(v.city()).isEqualTo("Tanger");
        assertThat(v.confirmation()).isFalse();

        whatsApp();
        assertThat(visits.get(v.token()).confirmation()).isTrue();
    }

    @Test
    void ownerListingsAreNotBookableOnline() {
        OrganizationEntity owner = new OrganizationEntity();
        owner.setOrgId("OWN-visites");
        owner.setOrgType(OrganizationEntity.TYPE_OWNER);
        owner.setDisplayName("Particulier");
        organizations.save(owner);
        Annonce a =
                testDataBuilder
                        .annonceBuilder()
                        .withOrgId("OWN-visites")
                        .withStatus(AnnonceStatus.PUBLISHED)
                        .persist();

        assertThat(visits.availability(a.getId(), NOW).enabled()).isFalse();
    }

    @Test
    void publicEndpointsNeedNoAccount() throws Exception {
        open();
        member("agent-a");
        Annonce a = annonce("agent-a");

        mockMvc.perform(get("/api/v1/portal/annonces/" + a.getId() + "/visit-slots"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.slotMinutes").value(60));
        mockMvc.perform(get("/api/v1/portal/visits/inconnu")).andExpect(status().isNotFound());
    }

    @Test
    void settingsAreValidated() {
        VisitSettingsService.VisitSettings ok =
                new VisitSettingsService.VisitSettings(
                        true, List.of(1, 6), "09:30", "13:00", 45, 2, 21);
        VisitSettingsService.validate(ok);
        assertThatThrownBy(
                        () ->
                                VisitSettingsService.validate(
                                        new VisitSettingsService.VisitSettings(
                                                true, List.of(), "10:00", "18:00", 45, 3, 14)))
                .hasMessageContaining("au moins un jour");
        assertThatThrownBy(
                        () ->
                                VisitSettingsService.validate(
                                        new VisitSettingsService.VisitSettings(
                                                true, List.of(1), "18:00", "10:00", 45, 3, 14)))
                .hasMessageContaining("au moins une visite");
        assertThatThrownBy(
                        () ->
                                VisitSettingsService.validate(
                                        new VisitSettingsService.VisitSettings(
                                                true, List.of(1), "10:00", "18:00", 50, 3, 14)))
                .hasMessageContaining("30, 45, 60 ou 90");
    }

    /** La direction peut toucher à l'agenda d'un agent ; sans membre connecté, personne. */
    private void asManager(Runnable work) {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new TestingAuthenticationToken(
                                "chef", null, "ROLE_MANAGER", "ROLE_PRO"));
        try {
            orgScope.run(ORG, work);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
