package com.example.backend.calendar;

import com.example.backend.calendar.CalendarProvider.Pushed;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.integrations.connections.ConnectionStatus;
import com.example.backend.integrations.connections.IntegrationApps;
import com.example.backend.integrations.connections.IntegrationCloseHook;
import com.example.backend.integrations.connections.IntegrationConnection;
import com.example.backend.integrations.connections.IntegrationConnectionChanged;
import com.example.backend.integrations.connections.IntegrationConnectionRepository;
import com.example.backend.integrations.connections.IntegrationConnectionService;
import com.example.backend.integrations.connections.IntegrationConnectors;
import com.example.backend.integrations.connections.IntegrationProduct;
import com.example.backend.integrations.connections.IntegrationTokenService;
import com.example.backend.integrations.connections.ScopeLevel;
import com.example.backend.mandate.OrgScope;
import com.example.backend.meetings.Meeting;
import com.example.backend.meetings.MeetingParticipantRepository;
import com.example.backend.meetings.MeetingReply;
import com.example.backend.meetings.MeetingRepository;
import com.example.backend.meetings.MeetingStatus;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.NotificationService;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Agenda Google ou Outlook d'un membre de l'agence, branché sur le socle des intégrations (SF-15,
 * lot 1.4) : la connexion, les jetons et l'état sont ceux d'une {@code integration_connection}
 * (produit {@code CALENDAR}). À chaque synchronisation : ses rendez-vous Atlas des 90 prochains
 * jours deviennent des événements (créés, modifiés, retirés quand le rendez-vous est annulé ou
 * n'est plus le sien), ses réunions d'équipe aussi (SF-32), et ses plages occupées des 30 prochains
 * jours sont relevées pour que la réservation de visites en ligne ne les propose pas.
 *
 * <p>SF-16 : un rendez-vous « À distance » reçoit un lien Meet ou Teams, le client est invité quand
 * l'agent le coche, l'agenda choisi par le membre reçoit les événements, et ce que le membre change
 * dans son agenda revient dans Atlas : un événement déplacé déplace le rendez-vous si les règles de
 * l'agenda l'acceptent, un événement supprimé le laisse « À confirmer ». Atlas garde sa version
 * quand les deux ont changé (R-AGD-05).
 *
 * <p>Les routes {@code /api/v1/calendar/**} restent celles de l'écran Agenda ; elles délèguent au
 * socle (relier, délier).
 */
@Service
public class CalendarSyncService implements IntegrationCloseHook {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncService.class);

    /** États montrés par l'écran Agenda (contrat de {@code /api/v1/calendar}). */
    public static final String CONNECTED = "CONNECTED";

    public static final String RECONNECT = "RECONNECT";

    static final String RECONNECT_MESSAGE = "L’accès à votre agenda a été retiré : reconnectez-le.";

    static final int PUSH_DAYS = 90;

    /** Tout ce qui se planifie : 3 mois au plus. */
    static final int MEETING_DAYS = 93;

    static final int BUSY_DAYS = 30;

    /**
     * {@code state} : l'état du socle (SF-15) ; {@code calendarName} : l'agenda où Atlas écrit (nul
     * : l'agenda principal) ; {@code onlineMeetings} : {@code MEET} ou {@code TEAMS}.
     */
    public record Status(
            List<String> availableProviders,
            String provider,
            String accountEmail,
            String status,
            LocalDateTime lastSyncAt,
            String lastError,
            long eventsPushed,
            long busyBlocks,
            String state,
            String calendarId,
            String calendarName,
            String onlineMeetings) {}

    /** Un agenda du compte où Atlas peut écrire, pour l'écran. */
    public record CalendarChoice(String id, String name, boolean primary, boolean selected) {}

    private final IntegrationConnectionService integrations;
    private final IntegrationTokenService tokens;
    private final IntegrationConnectionRepository connections;
    private final IntegrationConnectors connectors;
    private final CalendarEventLinkRepository links;
    private final CalendarBusyBlockRepository blocks;
    private final AppointmentRepository appointments;
    private final MeetingRepository meetings;
    private final MeetingParticipantRepository guests;
    private final EntitlementService entitlements;
    private final AppointmentService appointmentService;
    private final NotificationService notifications;
    private final OrgScope orgScope;
    private final TransactionTemplate newTransaction;
    private final String baseUrl;
    private final ZoneId zone;
    Clock clock;

    public CalendarSyncService(
            IntegrationConnectionService integrations,
            IntegrationTokenService tokens,
            IntegrationConnectionRepository connections,
            IntegrationConnectors connectors,
            CalendarEventLinkRepository links,
            CalendarBusyBlockRepository blocks,
            AppointmentRepository appointments,
            MeetingRepository meetings,
            MeetingParticipantRepository guests,
            EntitlementService entitlements,
            AppointmentService appointmentService,
            NotificationService notifications,
            OrgScope orgScope,
            PlatformTransactionManager transactionManager,
            @Value("${atlas.consent.public-base-url:http://localhost:4200}") String baseUrl,
            @Value("${atlas.visits.zone:Africa/Casablanca}") String zone) {
        this.integrations = integrations;
        this.tokens = tokens;
        this.connections = connections;
        this.connectors = connectors;
        this.links = links;
        this.blocks = blocks;
        this.appointments = appointments;
        this.meetings = meetings;
        this.guests = guests;
        this.entitlements = entitlements;
        this.appointmentService = appointmentService;
        this.notifications = notifications;
        this.orgScope = orgScope;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.zone = ZoneId.of(zone);
        this.clock = Clock.system(this.zone);
    }

    private static String me() {
        return CurrentUser.id()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    /** Agenda en service du membre : la connexion d'agenda la plus récente non déconnectée. */
    private Optional<IntegrationConnection> current(String orgId, String userId) {
        return connections
                .findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
                        orgId, userId, IntegrationProduct.CALENDAR)
                .stream()
                .filter(c -> c.getStatus() != ConnectionStatus.DECONNECTEE)
                .findFirst();
    }

    // ── écran du membre ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Status status() {
        List<String> available =
                connectors.all().stream()
                        .filter(c -> c.product() == IntegrationProduct.CALENDAR)
                        .filter(c -> c.configured())
                        .map(c -> c.provider().name())
                        .sorted()
                        .toList();
        return current(TenantContext.getOrgId(), me())
                .map(
                        c ->
                                new Status(
                                        available,
                                        c.getProvider().name(),
                                        c.getAccountLabel(),
                                        screenStatus(c),
                                        c.getLastSyncAt(),
                                        screenError(c),
                                        links.countByConnectionId(c.getId()),
                                        blocks.countByConnectionId(c.getId()),
                                        c.getStatus().name(),
                                        c.getTargetId(),
                                        c.getTargetLabel(),
                                        c.getProvider().name().equals(CalendarProvider.GOOGLE)
                                                ? "MEET"
                                                : "TEAMS"))
                .orElse(
                        new Status(
                                available, null, null, null, null, null, 0, 0, null, null, null,
                                null));
    }

    static String screenStatus(IntegrationConnection c) {
        return c.getStatus() == ConnectionStatus.A_RECONNECTER ? RECONNECT : CONNECTED;
    }

    static String screenError(IntegrationConnection c) {
        return switch (c.getStatus()) {
            case A_RECONNECTER -> RECONNECT_MESSAGE;
            case SUSPENDUE ->
                    "Momentanément indisponible : la synchronisation reprendra d’elle-même.";
            default ->
                    c.getFailureCount() > 0 || c.getStatus() == ConnectionStatus.EN_ERREUR
                            ? "Synchronisation incomplète : le fournisseur n’a pas répondu,"
                                    + " nouvel essai automatique."
                            : null;
        };
    }

    /** Adresse de connexion chez le fournisseur ; le retour arrive au socle. */
    @Transactional
    public String start(String providerId) {
        return integrations.start(
                IntegrationProduct.CALENDAR, IntegrationApps.provider(providerId), ScopeLevel.USER);
    }

    /** Ancienne adresse de retour : traitée par le socle (retirée au lot 1.6). */
    @Transactional
    public String callback(String code, String state, String error, String browser) {
        return integrations.callback(code, state, error, browser);
    }

    @Transactional
    public Status syncMine() {
        IntegrationConnection c =
                current(TenantContext.getOrgId(), me())
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Aucun agenda connecté."));
        syncQuietly(c);
        return status();
    }

    /**
     * Déconnecte : le socle ferme la connexion. Les événements créés par Atlas restent dans
     * l'agenda, sauf si le membre choisit « Les effacer aussi » ({@code purge}, EX-AGD-011).
     */
    @Transactional
    public void disconnect(boolean purge) {
        for (IntegrationConnection c :
                connections.findByOrgIdAndUserIdAndProductOrderByStatusSinceDesc(
                        TenantContext.getOrgId(), me(), IntegrationProduct.CALENDAR)) {
            if (c.getStatus() != ConnectionStatus.DECONNECTEE) {
                integrations.disconnect(c.getId(), purge);
            }
        }
    }

    /**
     * Agendas du compte relié où Atlas peut écrire (EX-AGD-010) ; vide si l'éditeur ne répond pas.
     */
    @Transactional
    public List<CalendarChoice> calendars() {
        IntegrationConnection c = connected();
        CalendarProvider p = calendar(c);
        List<CalendarProvider.Choice> found =
                tokens.call(c, access -> CalendarConnector.translated(() -> p.calendars(access)))
                        .orElse(List.of());
        List<CalendarChoice> out = new ArrayList<>();
        for (CalendarProvider.Choice x : found) {
            boolean selected =
                    c.getTargetId() == null ? x.primary() : c.getTargetId().equals(x.id());
            out.add(new CalendarChoice(x.id(), x.name(), x.primary(), selected));
        }
        return out;
    }

    /**
     * Le membre choisit l'agenda où écrire. Les événements déjà créés sont retirés de l'ancien
     * agenda et recréés dans le nouveau à la synchronisation qui suit.
     */
    @Transactional
    public Status chooseCalendar(String calendarId) {
        IntegrationConnection c = connected();
        CalendarProvider p = calendar(c);
        List<CalendarProvider.Choice> found =
                tokens.call(c, access -> CalendarConnector.translated(() -> p.calendars(access)))
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.SERVICE_UNAVAILABLE,
                                                "CALENDAR_UNAVAILABLE: votre agenda ne répond pas,"
                                                        + " réessayez dans quelques minutes."));
        CalendarProvider.Choice chosen =
                found.stream()
                        .filter(x -> x.id().equals(calendarId))
                        .findFirst()
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.BAD_REQUEST,
                                                "CALENDAR_UNKNOWN: cet agenda n'est pas dans votre"
                                                        + " compte, ou Atlas ne peut pas y écrire."));
        String target = chosen.primary() ? null : chosen.id();
        if (java.util.Objects.equals(target, c.getTargetId())) {
            return status();
        }
        List<CalendarEventLink> pushed = links.findByConnectionId(c.getId());
        boolean moved =
                tokens.call(
                                c,
                                access ->
                                        CalendarConnector.translated(
                                                () -> {
                                                    for (CalendarEventLink l : pushed) {
                                                        p.deleteEvent(
                                                                access,
                                                                c.getTargetId(),
                                                                l.getExternalId());
                                                    }
                                                    return Boolean.TRUE;
                                                }))
                        .orElse(false);
        if (!moved) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "CALENDAR_UNAVAILABLE: votre agenda ne répond pas, réessayez dans quelques"
                            + " minutes.");
        }
        links.deleteAll(pushed);
        links.flush();
        c.setTarget(target, chosen.name());
        connections.save(c);
        syncQuietly(c);
        return status();
    }

    private IntegrationConnection connected() {
        return current(TenantContext.getOrgId(), me())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Aucun agenda connecté."));
    }

    // ── socle ────────────────────────────────────────────────────────────────

    @Override
    public IntegrationProduct product() {
        return IntegrationProduct.CALENDAR;
    }

    /**
     * Avant la fermeture, tant que les jetons sont là. Le membre a choisi « Les effacer aussi », ou
     * relie un autre agenda ({@code purge}) : les événements créés par Atlas sont retirés de
     * l'agenda (au mieux). Sinon ils y restent, figés (EX-AGD-011, D-INT-04). Ce qui dépend de la
     * connexion est effacé dans Atlas.
     */
    @Override
    public void beforeClose(IntegrationConnection c, boolean purge) {
        List<CalendarEventLink> pushed = links.findByConnectionId(c.getId());
        if (purge && !pushed.isEmpty()) {
            try {
                String access = tokens.validAccessToken(c);
                CalendarProvider p = calendar(c);
                for (CalendarEventLink l : pushed) {
                    p.deleteEvent(access, c.getTargetId(), l.getExternalId());
                }
            } catch (RuntimeException e) {
                log.info("Événements non retirés à la déconnexion : {}", e.getMessage());
            }
        }
        blocks.deleteByConnection(c.getId());
        links.deleteAll(pushed);
    }

    /** Agenda relié ou synchronisation demandée : synchronise après commit. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onConnectionChanged(IntegrationConnectionChanged e) {
        if (e.product() != IntegrationProduct.CALENDAR
                || e.change() == IntegrationConnectionChanged.Change.DISCONNECTED) {
            return;
        }
        try {
            newTransaction.executeWithoutResult(
                    s -> orgScope.run(e.orgId(), () -> syncById(e.connectionId())));
        } catch (RuntimeException ex) {
            log.warn("Agenda {} non synchronisé : {}", e.connectionId(), ex.getMessage());
        }
    }

    // ── synchronisation ──────────────────────────────────────────────────────

    @Transactional
    public void syncById(Long connectionId) {
        connections
                .findById(connectionId)
                .filter(c -> c.getProduct() == IntegrationProduct.CALENDAR)
                .ifPresent(this::syncQuietly);
    }

    /**
     * Synchronise sans lever : jeton, refus du fournisseur (« à reconnecter ») et pannes passagères
     * (nouvel essai à délai croissant) sont gérés par le socle.
     */
    @Transactional
    public void syncQuietly(IntegrationConnection c) {
        tokens.call(
                c,
                access ->
                        CalendarConnector.translated(
                                () -> {
                                    sync(c, access);
                                    return Boolean.TRUE;
                                }));
    }

    void sync(IntegrationConnection c, String access) {
        CalendarProvider p = calendar(c);
        LocalDateTime now = LocalDateTime.now(clock);

        // 1. Rendez-vous et réunions Atlas → événements.
        List<CalendarEventLink> known = links.findByConnectionId(c.getId());
        pushAppointments(c, p, access, known, now);
        Set<CalendarProvider.Interval> meetingTimes = pushMeetings(c, p, access, known, now);

        // 2. Plages occupées de l'agenda externe (30 jours).
        Instant from = now.atZone(zone).toInstant();
        List<CalendarProvider.Interval> busy =
                p.busy(access, from, from.plusSeconds(BUSY_DAYS * 86400L));
        blocks.deleteByConnection(c.getId());
        for (CalendarProvider.Interval i : busy) {
            // Une réunion prend déjà son créneau dans Atlas, et le rend aussitôt déclinée.
            if (meetingTimes.contains(i)) {
                continue;
            }
            CalendarBusyBlock b = new CalendarBusyBlock();
            b.setOrgId(c.getOrgId());
            b.setConnectionId(c.getId());
            b.setUserId(c.getUserId());
            b.setStartAt(LocalDateTime.ofInstant(i.start(), zone));
            b.setEndAt(LocalDateTime.ofInstant(i.end(), zone));
            b.setCreatedAt(now);
            b.setUpdatedAt(now);
            blocks.save(b);
        }
    }

    private void pushAppointments(
            IntegrationConnection c,
            CalendarProvider p,
            String access,
            List<CalendarEventLink> known,
            LocalDateTime now) {
        Map<Long, CalendarEventLink> pushed = new HashMap<>();
        known.stream()
                .filter(l -> l.getAppointmentId() != null)
                .forEach(l -> pushed.put(l.getAppointmentId(), l));
        for (AppointmentEntity a :
                appointments.findForAgent(
                        c.getOrgId(), c.getUserId(), now.minusDays(1), now.plusDays(PUSH_DAYS))) {
            CalendarEventLink link = pushed.remove(a.getId());
            if (a.getStatus() == AppointmentStatus.CANCELLED) {
                if (link != null) {
                    remove(c, p, access, link);
                }
                continue;
            }
            if (a.getCalendarRemovedAt() != null) {
                // Supprimé dans l'agenda : rien n'y revient tant que l'agent n'a pas choisi.
                if (link != null) {
                    links.delete(link);
                }
                continue;
            }
            if (link != null && a.getEndTime() != null && a.getEndTime().isBefore(now)) {
                // Rendez-vous passé : l'événement reste tel quel, ce qu'en fait le membre aussi.
                continue;
            }
            if (link != null && !pull(c, p, access, link, a, now)) {
                continue;
            }
            CalendarProvider.Event ev = event(a);
            push(
                    c,
                    p,
                    access,
                    link,
                    ev,
                    l -> l.setAppointmentId(a.getId()),
                    out -> {
                        // Le lien Meet ou Teams est gardé : l'événement n'est pas renvoyé pour lui.
                        keepMeetingLink(c, a, ev, out.meetingUrl());
                        return event(a);
                    });
        }
        // Liens restants : rendez-vous supprimé ou confié à un autre agent → événement retiré ;
        // rendez-vous passé → l'événement reste tel quel.
        for (CalendarEventLink l : pushed.values()) {
            Optional<AppointmentEntity> a = appointments.findById(l.getAppointmentId());
            boolean gone =
                    a.isEmpty()
                            || !c.getUserId().equals(a.get().getAssignedTo())
                            || a.get().getStatus() == AppointmentStatus.CANCELLED;
            if (gone) {
                remove(c, p, access, l);
            }
        }
    }

    /**
     * Ce que le membre a changé dans son agenda depuis la dernière synchronisation (EX-AGD-008,
     * 009, R-AGD-05). Renvoie {@code false} quand l'événement a été supprimé : le rendez-vous est
     * alors « À confirmer » et n'est pas recréé.
     */
    private boolean pull(
            IntegrationConnection c,
            CalendarProvider p,
            String access,
            CalendarEventLink link,
            AppointmentEntity a,
            LocalDateTime now) {
        Optional<CalendarProvider.Remote> found =
                p.event(access, c.getTargetId(), link.getExternalId());
        if (found.isEmpty() || found.get().cancelled()) {
            links.delete(link);
            {
                appointmentService.removedFromCalendar(a, now);
                tell(
                        c,
                        a,
                        "Rendez-vous retiré de votre agenda",
                        "Vous avez supprimé ce rendez-vous de votre agenda. Il reste dans Atlas,"
                                + " à confirmer : gardez-le ou annulez-le.");
            }
            return false;
        }
        CalendarProvider.Remote r = found.get();
        // Lien Meet arrivé après la création de l'événement.
        if (r.meetingUrl() != null) {
            keepMeetingLink(c, a, event(a), r.meetingUrl());
        }
        if (r.version() == null || r.version().equals(link.getExternalEtag())) {
            return true;
        }
        boolean firstRead = link.getExternalEtag() == null;
        link.setExternalEtag(r.version());
        links.save(link);
        if (firstRead || r.start() == null || r.end() == null) {
            return true;
        }
        CalendarProvider.Event atlas = event(a);
        if (r.start().equals(atlas.start()) && r.end().equals(atlas.end())) {
            return true;
        }
        if (!sha256(atlas.toString()).equals(link.getContentHash())) {
            // Modifié des deux côtés : Atlas garde le sien et le renvoie dans l'agenda.
            tell(
                    c,
                    a,
                    "Déplacement non repris",
                    "Ce rendez-vous a été changé dans Atlas et dans votre agenda. Atlas garde"
                            + " sa version, remise dans votre agenda.");
            return true;
        }
        String refused =
                appointmentService.moveFromCalendar(
                        a,
                        LocalDateTime.ofInstant(r.start(), zone),
                        LocalDateTime.ofInstant(r.end(), zone));
        if (refused != null) {
            // Le rendez-vous Atlas garde son créneau, remis dans l'agenda.
            link.setContentHash("");
            links.save(link);
            tell(
                    c,
                    a,
                    "Déplacement non repris",
                    "Le déplacement fait dans votre agenda "
                            + why(refused)
                            + ". Le rendez-vous Atlas garde son créneau.");
        }
        return true;
    }

    /**
     * Lien donné par l'agenda, gardé sur le rendez-vous. Un compte qui n'a pas de Teams (Outlook
     * personnel) laisse le lien à l'agent.
     */
    private void keepMeetingLink(
            IntegrationConnection c,
            AppointmentEntity a,
            CalendarProvider.Event sent,
            String meetingUrl) {
        if (!sent.wantsConference()) {
            return;
        }
        if (meetingUrl != null) {
            a.setMeetingUrl(meetingUrl);
            appointments.save(a);
        } else if (CalendarProvider.MICROSOFT.equals(c.getProvider().name())) {
            a.setMeetingLinkUnavailable(true);
            appointments.save(a);
        }
    }

    /** Pourquoi un déplacement fait dans l'agenda n'est pas repris (règles de l'agenda Atlas). */
    static String why(String code) {
        return switch (code) {
            case "AGENDA_CONFLICT" -> "chevauche un autre rendez-vous";
            case "AGENDA_OUTSIDE_HOURS" ->
                    "tombe hors des heures de rendez-vous (du lundi au samedi, de 9 h à 19 h)";
            case "AGENDA_PAST" -> "le place dans le passé";
            case "AGENDA_TOO_FAR" -> "le place à plus de 3 mois";
            case "AGENDA_TOO_LONG" -> "dépasse 4 heures ou change de jour";
            case "AGENDA_DOSSIER_LOST" -> "concerne un dossier perdu";
            default -> "n'est pas accepté par l'agenda Atlas";
        };
    }

    /** Avis à l'agent dans Atlas, qui ouvre les rendez-vous du dossier. */
    private void tell(
            IntegrationConnection c, AppointmentEntity a, String subject, String message) {
        Long dossierId = a.getDossier() == null ? null : a.getDossier().getId();
        try {
            notifications.createInAppNotification(
                    c.getOrgId(),
                    dossierId,
                    c.getUserId(),
                    subject,
                    message,
                    dossierId == null
                            ? "/pro/agenda"
                            : "/pro/dossiers/" + dossierId + "?onglet=rendezvous");
        } catch (RuntimeException e) {
            log.info("Avis d'agenda non envoyé : {}", e.getMessage());
        }
    }

    /**
     * Réunions d'équipe non déclinées (SF-32). Une réunion passée ou finie reste dans l'agenda ;
     * module coupé, celles à venir en sortent. Rend les heures poussées.
     */
    private Set<CalendarProvider.Interval> pushMeetings(
            IntegrationConnection c,
            CalendarProvider p,
            String access,
            List<CalendarEventLink> known,
            LocalDateTime now) {
        Map<Long, CalendarEventLink> pushed = new HashMap<>();
        known.stream()
                .filter(l -> l.getMeetingId() != null)
                .forEach(l -> pushed.put(l.getMeetingId(), l));
        boolean on = entitlements.isEnabled(c.getOrgId(), Feature.MODULE_MEETING);
        List<Meeting> expected =
                on
                        ? guests.expected(
                                c.getOrgId(),
                                c.getUserId(),
                                now.minusDays(1),
                                now.plusDays(MEETING_DAYS))
                        : List.of();
        Set<CalendarProvider.Interval> times = new HashSet<>();
        for (Meeting m : expected) {
            CalendarProvider.Event ev = event(m);
            push(c, p, access, pushed.remove(m.getId()), ev, l -> l.setMeetingId(m.getId()), null);
            times.add(new CalendarProvider.Interval(ev.start(), ev.end()));
        }
        for (CalendarEventLink l : pushed.values()) {
            Optional<Meeting> m = meetings.findByIdAndOrgId(l.getMeetingId(), c.getOrgId());
            boolean gone =
                    m.isEmpty()
                            || m.get().getStatus() == MeetingStatus.CANCELLED
                            || (!on && m.get().getEndTime().isAfter(now))
                            || guests.findByMeetingIdAndUserId(l.getMeetingId(), c.getUserId())
                                    .filter(g -> g.getReply() != MeetingReply.DECLINED)
                                    .isEmpty();
            if (gone) {
                remove(c, p, access, l);
            }
        }
        return times;
    }

    /**
     * Crée l'événement, ou le modifie si son contenu a changé ; renvoie ce que l'éditeur a
     * enregistré, ou {@code null} sans changement. {@code after} : le contenu une fois le lien de
     * visioconférence gardé, pour ne pas renvoyer l'événement à la synchronisation suivante.
     */
    private Pushed push(
            IntegrationConnection c,
            CalendarProvider p,
            String access,
            CalendarEventLink link,
            CalendarProvider.Event ev,
            Consumer<CalendarEventLink> source,
            java.util.function.Function<Pushed, CalendarProvider.Event> settle) {
        String hash = sha256(ev.toString());
        if (link != null && hash.equals(link.getContentHash())) {
            return null;
        }
        if (link != null) {
            try {
                Pushed out = p.updateEvent(access, c.getTargetId(), link.getExternalId(), ev);
                link.setContentHash(settle == null ? hash : sha256(settle.apply(out).toString()));
                link.setExternalEtag(out.version());
                link.setUpdatedAt(LocalDateTime.now(clock));
                links.save(link);
                return out;
            } catch (CalendarProvider.ProviderException gone) {
                if (!"EVENT_GONE".equals(gone.getMessage())) {
                    throw gone;
                }
                // Disparu de l'agenda entre la relecture et l'envoi : on le recrée.
                links.delete(link);
                links.flush();
            }
        }
        Pushed out = p.createEvent(access, c.getTargetId(), ev);
        CalendarEventLink l = new CalendarEventLink();
        l.setOrgId(c.getOrgId());
        l.setConnectionId(c.getId());
        source.accept(l);
        l.setExternalId(out.id());
        l.setExternalEtag(out.version());
        l.setContentHash(settle == null ? hash : sha256(settle.apply(out).toString()));
        LocalDateTime now = LocalDateTime.now(clock);
        l.setCreatedAt(now);
        l.setUpdatedAt(now);
        links.save(l);
        return out;
    }

    private void remove(
            IntegrationConnection c, CalendarProvider p, String access, CalendarEventLink link) {
        p.deleteEvent(access, c.getTargetId(), link.getExternalId());
        links.delete(link);
    }

    /** Titre et lien seulement : ni ordre du jour ni invités ne partent chez l'éditeur. */
    CalendarProvider.Event event(Meeting m) {
        return new CalendarProvider.Event(
                m.getTitle(),
                "Réunion d’équipe Atlas : " + baseUrl + "/pro/reunions/" + m.getId(),
                null,
                m.getStartTime().atZone(zone).toInstant(),
                m.getEndTime().atZone(zone).toInstant());
    }

    /**
     * Le client invité (R-AGD-04) lit l'événement : il n'y trouve ni les notes de l'agent ni le
     * lien du dossier, seulement le lieu et le lien de visioconférence.
     */
    CalendarProvider.Event event(AppointmentEntity a) {
        String client = a.getDossier() == null ? null : a.getDossier().getLeadName();
        String title =
                "Rendez-vous Atlas" + (client == null || client.isBlank() ? "" : " — " + client);
        String email = a.getDossier() == null ? null : a.getDossier().getLeadEmail();
        List<String> attendees =
                a.isInviteClient() && email != null && !email.isBlank()
                        ? List.of(email.trim())
                        : List.of();
        // Sans Teams (Outlook personnel), plus de demande de lien : l'agent l'ajoute lui-même.
        boolean remote =
                a.isRemote() && !(a.isMeetingLinkUnavailable() && a.getMeetingUrl() == null);
        StringBuilder d = new StringBuilder();
        if (remote && a.getMeetingUrl() != null) {
            d.append("Visioconférence : ").append(a.getMeetingUrl()).append("\n\n");
        }
        if (attendees.isEmpty()) {
            if (a.getNotes() != null && !a.getNotes().isBlank()) {
                d.append(a.getNotes().trim()).append("\n\n");
            }
            if (a.getDossier() != null) {
                d.append("Dossier : ")
                        .append(baseUrl)
                        .append("/pro/dossiers/")
                        .append(a.getDossier().getId());
            }
        }
        LocalDateTime end = a.getEndTime() != null ? a.getEndTime() : a.getStartTime().plusHours(1);
        return new CalendarProvider.Event(
                title,
                d.toString().strip(),
                a.getLocation() == null || a.getLocation().isBlank() ? null : a.getLocation(),
                a.getStartTime().atZone(zone).toInstant(),
                end.atZone(zone).toInstant(),
                remote,
                remote ? a.getMeetingUrl() : null,
                attendees);
    }

    private CalendarProvider calendar(IntegrationConnection c) {
        return connectors
                .find(c.getProvider(), IntegrationProduct.CALENDAR)
                .filter(CalendarConnector.class::isInstance)
                .map(x -> ((CalendarConnector) x).calendar())
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Agenda inconnu : " + c.getProvider()));
    }

    static String sha256(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
