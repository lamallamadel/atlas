package com.example.backend.visits;

import com.example.backend.agenda.AgendaBlockRepository;
import com.example.backend.agenda.AgendaConflicts;
import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.dto.PortalLeadRequest;
import com.example.backend.dto.TeamMemberResponse;
import com.example.backend.entitlement.EntitlementService;
import com.example.backend.entitlement.Feature;
import com.example.backend.entity.Annonce;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.OrganizationEntity;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.mandate.OrgScope;
import com.example.backend.owner.PhoneNumbers;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.repository.DossierRepository;
import com.example.backend.repository.OrganizationRepository;
import com.example.backend.service.AppointmentService;
import com.example.backend.service.DossierAssignmentService;
import com.example.backend.service.PublicLeadService;
import com.example.backend.service.TeamDirectoryService;
import com.example.backend.visits.VisitSettingsService.VisitSettings;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Réservation de visites en ligne depuis la fiche annonce du portail (phase 4).
 *
 * <p>Les créneaux proposés sont ceux des jours et heures de visite de l'agence ({@link
 * VisitSettingsService}) où au moins un agent est libre : ni rendez-vous dans l'agenda, ni visite
 * déjà réservée. Le visiteur ne voit que des heures, jamais le nom de l'agent. À la réservation, le
 * créneau est revérifié dans la transaction ; l'agent de l'annonce passe en premier, sinon le moins
 * chargé. Le dossier du visiteur est créé comme une demande du portail (accord « suivi de la
 * demande »), attribué à cet agent, avec le rendez-vous à l'adresse du bien. La confirmation part
 * après validation ({@link VisitConfirmationService}).
 *
 * <p>Annonces d'agences seulement (les propriétaires gèrent leurs visites dans leur fil). Module
 * {@code module.visit_booking} et réglage {@code visits.enabled} de l'agence, désactivé par défaut.
 */
@Service
public class VisitBookingService {

    private static final Logger log = LoggerFactory.getLogger(VisitBookingService.class);

    /** Réservations à venir autorisées par numéro, toutes annonces confondues. */
    static final int MAX_ACTIVE_PER_PHONE = 3;

    static final String RULE = "visite réservée en ligne";

    public record SlotDay(LocalDate date, List<String> times) {}

    /**
     * @param enabled l'agence ouvre la réservation en ligne pour cette annonce
     * @param slotMinutes durée d'une visite
     * @param days jours qui ont au moins un créneau libre
     */
    public record Availability(boolean enabled, int slotMinutes, List<SlotDay> days) {
        static Availability closed() {
            return new Availability(false, 0, List.of());
        }
    }

    public record BookingRequest(
            String start, String name, String phone, String email, Boolean consent, String lang) {}

    /**
     * Ce que le visiteur voit de sa réservation (lien personnel).
     *
     * @param confirmation l'agence peut lui envoyer une confirmation (WhatsApp ou e-mail relié)
     */
    public record BookingView(
            String token,
            String status,
            LocalDateTime start,
            LocalDateTime end,
            Long annonceId,
            String annonceTitle,
            String city,
            String address,
            String agency,
            String phone,
            boolean cancellable,
            boolean confirmation) {}

    /** Visite réservée et validée : la confirmation part après validation. */
    public record VisitBookedEvent(Long bookingId, String orgId) {}

    /** Visite annulée par le visiteur : l'agent est prévenu. */
    public record VisitCancelledEvent(Long bookingId, String orgId) {}

    private record Context(
            Annonce annonce, OrganizationEntity org, VisitSettings settings, List<String> agents) {}

    private record Busy(String agent, LocalDateTime start, LocalDateTime end) {}

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.example.backend.calendar.CalendarBusyBlockRepository calendarBusy;

    private final PublicLeadService publicLeads;
    private final VisitSettingsService visitSettings;
    private final VisitBookingRepository bookings;
    private final AppointmentRepository appointments;
    private final AgendaBlockRepository agendaBlocks;
    private final AgendaConflicts conflicts;
    private final AppointmentService appointmentService;
    private final DossierRepository dossiers;
    private final DossierAssignmentService assignment;
    private final OrganizationRepository organizations;
    private final TeamDirectoryService teamDirectory;
    private final EntitlementService entitlements;
    private final OrgScope orgScope;
    private final VisitConfirmationService confirmations;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public VisitBookingService(
            PublicLeadService publicLeads,
            VisitSettingsService visitSettings,
            VisitBookingRepository bookings,
            AppointmentRepository appointments,
            AgendaBlockRepository agendaBlocks,
            AgendaConflicts conflicts,
            AppointmentService appointmentService,
            DossierRepository dossiers,
            DossierAssignmentService assignment,
            OrganizationRepository organizations,
            TeamDirectoryService teamDirectory,
            EntitlementService entitlements,
            OrgScope orgScope,
            VisitConfirmationService confirmations,
            ApplicationEventPublisher events,
            @Value("${atlas.visits.zone:Africa/Casablanca}") String zone) {
        this.publicLeads = publicLeads;
        this.visitSettings = visitSettings;
        this.bookings = bookings;
        this.appointments = appointments;
        this.agendaBlocks = agendaBlocks;
        this.conflicts = conflicts;
        this.appointmentService = appointmentService;
        this.dossiers = dossiers;
        this.assignment = assignment;
        this.organizations = organizations;
        this.teamDirectory = teamDirectory;
        this.entitlements = entitlements;
        this.orgScope = orgScope;
        this.confirmations = confirmations;
        this.events = events;
        this.clock = Clock.system(ZoneId.of(zone));
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MINUTES);
    }

    // ---------------------------------------------------------------- créneaux

    @Transactional(readOnly = true)
    public Availability availability(Long annonceId) {
        return availability(annonceId, now());
    }

    Availability availability(Long annonceId, LocalDateTime now) {
        Optional<Context> ctx = context(annonceId);
        if (ctx.isEmpty()) {
            return Availability.closed();
        }
        VisitSettings s = ctx.get().settings();
        Map<LocalDate, List<String>> byDay = new LinkedHashMap<>();
        for (Map.Entry<LocalDateTime, List<String>> slot : freeSlots(ctx.get(), now).entrySet()) {
            byDay.computeIfAbsent(slot.getKey().toLocalDate(), d -> new ArrayList<>())
                    .add(slot.getKey().toLocalTime().toString());
        }
        List<SlotDay> days =
                byDay.entrySet().stream().map(e -> new SlotDay(e.getKey(), e.getValue())).toList();
        return new Availability(true, s.slotMinutes(), days);
    }

    /** Créneaux libres → agents libres, dans l'ordre de préférence. */
    private Map<LocalDateTime, List<String>> freeSlots(Context ctx, LocalDateTime now) {
        VisitSettings s = ctx.settings();
        LocalDate first = now.toLocalDate();
        LocalDate last = first.plusDays(s.horizonDays() - 1L);
        LocalDateTime earliest = now.plusHours(s.minNoticeHours());
        List<Busy> busy = busy(ctx, first.atStartOfDay(), last.plusDays(1).atStartOfDay());

        // Agent de l'annonce d'abord, puis les moins chargés sur la période.
        Map<String, Long> load = new HashMap<>();
        busy.forEach(b -> load.merge(b.agent(), 1L, Long::sum));
        String lister = ctx.annonce().getCreatedBy();
        List<String> order = new ArrayList<>(ctx.agents());
        order.sort(
                Comparator.comparing((String a) -> !a.equals(lister))
                        .thenComparing(a -> load.getOrDefault(a, 0L)));

        Map<LocalDateTime, List<String>> out = new LinkedHashMap<>();
        LocalTime open = s.startTime();
        LocalTime close = s.endTime();
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            if (!s.days().contains(day.getDayOfWeek().getValue())) {
                continue;
            }
            for (LocalTime t = open;
                    !t.plusMinutes(s.slotMinutes()).isAfter(close)
                            && !t.plusMinutes(s.slotMinutes()).isBefore(t);
                    t = t.plusMinutes(s.slotMinutes())) {
                LocalDateTime start = day.atTime(t);
                if (start.isBefore(earliest)) {
                    continue;
                }
                LocalDateTime end = start.plusMinutes(s.slotMinutes());
                List<String> free =
                        order.stream()
                                .filter(
                                        a ->
                                                busy.stream()
                                                        .noneMatch(
                                                                b ->
                                                                        b.agent().equals(a)
                                                                                && b.start()
                                                                                        .isBefore(
                                                                                                end)
                                                                                && b.end()
                                                                                        .isAfter(
                                                                                                start)))
                                .toList();
                if (!free.isEmpty()) {
                    out.put(start, free);
                }
            }
        }
        return out;
    }

    /** Rendez-vous non annulés des agents (sans heure de fin : une heure). */
    private List<Busy> busy(Context ctx, LocalDateTime from, LocalDateTime to) {
        List<Busy> out = new ArrayList<>();
        for (Object[] row :
                bookings.findBusy(
                        ctx.org().getOrgId(),
                        ctx.agents(),
                        AppointmentStatus.CANCELLED,
                        from.minusDays(1),
                        to)) {
            LocalDateTime start = (LocalDateTime) row[1];
            LocalDateTime end = row[2] != null ? (LocalDateTime) row[2] : start.plusHours(1);
            if (end.isAfter(from)) {
                out.add(new Busy((String) row[0], start, end));
            }
        }
        // Plages occupées des agendas Google / Outlook connectés par les agents.
        if (calendarBusy != null && !ctx.agents().isEmpty()) {
            for (var b : calendarBusy.findBusy(ctx.org().getOrgId(), ctx.agents(), from, to)) {
                out.add(new Busy(b.getUserId(), b.getStartAt(), b.getEndAt()));
            }
        }
        if (!ctx.agents().isEmpty()) {
            for (var b : agendaBlocks.busy(ctx.org().getOrgId(), ctx.agents(), from, to)) {
                out.add(new Busy(b.getUserId(), b.getStartTime(), b.getEndTime()));
            }
            conflicts
                    .teamTime(ctx.org().getOrgId(), from, to)
                    .forEach(t -> out.add(new Busy(t.member(), t.start(), t.end())));
        }
        return out;
    }

    /** L'annonce accepte des réservations : agence, module actif, réglage ouvert, agents. */
    private Optional<Context> context(Long annonceId) {
        Annonce annonce = publicLeads.findPublicAnnonce(annonceId).orElse(null);
        if (annonce == null) {
            return Optional.empty();
        }
        OrganizationEntity org = organizations.findByOrgId(annonce.getOrgId()).orElse(null);
        if (org == null
                || org.isOwner()
                || !entitlements.isEnabled(org.getOrgId(), Feature.MODULE_VISIT_BOOKING)) {
            return Optional.empty();
        }
        VisitSettings settings = visitSettings.get(org.getOrgId());
        if (!settings.enabled()) {
            return Optional.empty();
        }
        List<TeamMemberResponse> members = teamDirectory.team(org.getOrgId()).members();
        List<TeamMemberResponse> agents =
                members.stream().filter(m -> "AGENT".equals(m.role())).toList();
        List<String> pool =
                new ArrayList<>(
                        (agents.isEmpty() ? members : agents)
                                .stream().map(TeamMemberResponse::userId).toList());
        // L'agent de l'annonce fait les visites de son bien, même s'il est manager.
        members.stream()
                .map(TeamMemberResponse::userId)
                .filter(id -> id.equals(annonce.getCreatedBy()) && !pool.contains(id))
                .findFirst()
                .ifPresent(pool::add);
        if (pool.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Context(annonce, org, settings, pool));
    }

    // ---------------------------------------------------------------- réservation

    @Transactional
    public BookingView book(Long annonceId, BookingRequest in, String ip, String userAgent) {
        return book(annonceId, in, ip, userAgent, now());
    }

    BookingView book(
            Long annonceId, BookingRequest in, String ip, String userAgent, LocalDateTime now) {
        if (in == null || !Boolean.TRUE.equals(in.consent())) {
            throw bad("CONSENT_REQUIRED", "cochez la case pour accepter d'être recontacté(e).");
        }
        if (in.name() == null || in.name().isBlank()) {
            throw bad("NAME_REQUIRED", "indiquez votre nom.");
        }
        String phone =
                PhoneNumbers.normalize(in.phone())
                        .orElseThrow(
                                () -> bad("PHONE_INVALID", "indiquez un numéro de téléphone."));
        LocalDateTime start;
        try {
            start = LocalDateTime.parse(in.start()).truncatedTo(ChronoUnit.MINUTES);
        } catch (DateTimeParseException | NullPointerException e) {
            throw bad("SLOT_INVALID", "choisissez un créneau.");
        }
        Context ctx =
                context(annonceId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "VISITS_UNAVAILABLE: cette annonce ne propose pas"
                                                        + " de réservation en ligne."));

        long active =
                orgScope.unfiltered(
                        () ->
                                bookings.countByPhoneAndStatusAndStartTimeAfter(
                                        phone, VisitBookingEntity.BOOKED, now));
        if (active >= MAX_ACTIVE_PER_PHONE) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "TOO_MANY_BOOKINGS: vous avez déjà "
                            + MAX_ACTIVE_PER_PHONE
                            + " visites à venir. Annulez-en une pour en réserver une autre.");
        }
        if (orgScope.unfiltered(
                () ->
                        bookings.existsByPhoneAndAnnonceIdAndStatusAndStartTimeAfter(
                                phone, annonceId, VisitBookingEntity.BOOKED, now))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "ALREADY_BOOKED: vous avez déjà une visite prévue pour ce bien.");
        }

        List<String> free = freeSlots(ctx, now).get(start);
        if (free == null || free.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "SLOT_TAKEN: ce créneau vient d'être pris. Choisissez-en un autre.");
        }
        String agent = free.get(0);
        LocalDateTime end = start.plusMinutes(ctx.settings().slotMinutes());

        PortalLeadRequest lead = new PortalLeadRequest();
        lead.setAnnonceId(annonceId);
        lead.setRequestType("VISIT_BOOKED");
        lead.setName(in.name().trim());
        lead.setPhone(phone);
        lead.setEmail(in.email());
        lead.setConsent(true);
        // Le texte arabe de la case est gardé comme preuve si la page était en arabe (SF-31).
        lead.setLanguage(in.lang());
        lead.setMessage("Visite le " + VisitMessages.dateFr(start) + ".");
        Long dossierId = publicLeads.createLead(lead, ip, userAgent, false);

        String orgId = ctx.org().getOrgId();
        VisitBookingEntity saved =
                orgScope.as(
                        orgId,
                        () -> {
                            Dossier dossier =
                                    dossiers.findById(dossierId)
                                            .orElseThrow(IllegalStateException::new);
                            String agentName =
                                    teamDirectory
                                            .team(orgId)
                                            .find(agent)
                                            .map(TeamMemberResponse::name)
                                            .orElse(agent);
                            assignment.autoAssign(dossier, agent, agentName, RULE);

                            AppointmentCreateRequest rdv = new AppointmentCreateRequest();
                            rdv.setDossierId(dossierId);
                            rdv.setStartTime(start);
                            rdv.setEndTime(end);
                            rdv.setLocation(location(ctx.annonce()));
                            rdv.setAssignedTo(agent);
                            rdv.setStatus(AppointmentStatus.SCHEDULED);
                            rdv.setNotes(
                                    "Visite réservée en ligne par "
                                            + in.name().trim()
                                            + " — "
                                            + ctx.annonce().getTitle());
                            AppointmentResponse appointment =
                                    appointmentService.createFromPortal(rdv);

                            VisitBookingEntity b = new VisitBookingEntity();
                            b.setOrgId(orgId);
                            b.setAnnonceId(annonceId);
                            b.setDossierId(dossierId);
                            b.setAppointmentId(appointment.getId());
                            b.setAgentId(agent);
                            b.setToken(newToken());
                            b.setPhone(phone);
                            b.setStartTime(start);
                            b.setEndTime(end);
                            b.setStatus(VisitBookingEntity.BOOKED);
                            b.setLang("ar".equals(in.lang()) ? "ar" : "fr");
                            b.setSlotKey(agent + "|" + start);
                            b.setCreatedAt(LocalDateTime.now());
                            b.setUpdatedAt(LocalDateTime.now());
                            try {
                                return bookings.saveAndFlush(b);
                            } catch (DataIntegrityViolationException e) {
                                throw new ResponseStatusException(
                                        HttpStatus.CONFLICT,
                                        "SLOT_TAKEN: ce créneau vient d'être pris. Choisissez-en"
                                                + " un autre.");
                            }
                        });
        events.publishEvent(new VisitBookedEvent(saved.getId(), orgId));
        log.info(
                "Visite réservée en ligne : annonce={}, dossier={}, début={}, tél={}",
                annonceId,
                dossierId,
                start,
                PhoneNumbers.mask(phone));
        return view(saved, ctx.annonce(), ctx.org(), now);
    }

    // ---------------------------------------------------------------- lien personnel

    @Transactional(readOnly = true)
    public BookingView get(String token) {
        VisitBookingEntity b = find(token);
        return orgScope.as(b.getOrgId(), () -> view(b, now()));
    }

    @Transactional
    /**
     * L'agence annule ou supprime le rendez-vous d'une visite réservée en ligne : la réservation
     * est annulée et son créneau libéré. Sans cela, le créneau paraît libre mais toute nouvelle
     * réservation échoue (SLOT_TAKEN), et le visiteur reste compté comme ayant une visite prévue.
     */
    @org.springframework.context.event.EventListener
    public void onAppointmentCancelled(com.example.backend.event.AppointmentCancelledEvent event) {
        orgScope.run(
                event.orgId(),
                () ->
                        bookings.findByAppointmentId(event.appointmentId())
                                .filter(b -> VisitBookingEntity.BOOKED.equals(b.getStatus()))
                                .ifPresent(
                                        b -> {
                                            b.setStatus(VisitBookingEntity.CANCELLED);
                                            b.setCancelledAt(LocalDateTime.now());
                                            b.setSlotKey(null);
                                            b.setUpdatedAt(LocalDateTime.now());
                                            bookings.save(b);
                                        }));
    }

    public BookingView cancel(String token) {
        return cancel(token, now());
    }

    BookingView cancel(String token, LocalDateTime now) {
        VisitBookingEntity b = find(token);
        return orgScope.as(
                b.getOrgId(),
                () -> {
                    if (!"BOOKED".equals(status(b, now))) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT,
                                "NOT_CANCELLABLE: cette visite ne peut plus être annulée.");
                    }
                    b.setStatus(VisitBookingEntity.CANCELLED);
                    b.setCancelledAt(LocalDateTime.now());
                    b.setSlotKey(null);
                    b.setUpdatedAt(LocalDateTime.now());
                    bookings.save(b);
                    appointments
                            .findById(b.getAppointmentId())
                            .ifPresent(
                                    a -> {
                                        a.setStatus(AppointmentStatus.CANCELLED);
                                        a.setUpdatedAt(LocalDateTime.now());
                                        String note = "Annulée par le visiteur depuis son lien.";
                                        a.setNotes(
                                                a.getNotes() == null
                                                        ? note
                                                        : a.getNotes() + "\n" + note);
                                        appointments.save(a);
                                    });
                    events.publishEvent(new VisitCancelledEvent(b.getId(), b.getOrgId()));
                    return view(b, now);
                });
    }

    private VisitBookingEntity find(String token) {
        if (token == null || token.isBlank()) {
            throw notFound();
        }
        return orgScope.unfiltered(() -> bookings.findByToken(token)).orElseThrow(this::notFound);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND: ce lien de visite n'existe pas.");
    }

    private BookingView view(VisitBookingEntity b, LocalDateTime now) {
        Annonce annonce = publicLeads.findAnyAnnonce(b.getAnnonceId()).orElse(null);
        OrganizationEntity org = organizations.findByOrgId(b.getOrgId()).orElse(null);
        return view(b, annonce, org, now);
    }

    private BookingView view(
            VisitBookingEntity b, Annonce annonce, OrganizationEntity org, LocalDateTime now) {
        String status = status(b, now);
        return new BookingView(
                b.getToken(),
                status,
                b.getStartTime(),
                b.getEndTime(),
                b.getAnnonceId(),
                annonce == null ? null : annonce.getTitle(),
                annonce == null ? null : annonce.getCity(),
                annonce == null || !"BOOKED".equals(status) ? null : street(annonce),
                org == null ? null : org.getDisplayName(),
                PhoneNumbers.mask(b.getPhone()),
                "BOOKED".equals(status),
                confirmations.canConfirm(
                        b,
                        dossiers.findById(b.getDossierId())
                                .map(Dossier::getLeadEmail)
                                .orElse(null)));
    }

    /** BOOKED, CANCELLED (par le visiteur ou l'agence) ou PAST. */
    String status(VisitBookingEntity b, LocalDateTime now) {
        if (VisitBookingEntity.CANCELLED.equals(b.getStatus())) {
            return VisitBookingEntity.CANCELLED;
        }
        boolean cancelledByAgency =
                appointments
                        .findById(b.getAppointmentId())
                        .map(a -> a.getStatus() == AppointmentStatus.CANCELLED)
                        .orElse(true);
        if (cancelledByAgency) {
            return VisitBookingEntity.CANCELLED;
        }
        return b.getStartTime().isAfter(now) ? VisitBookingEntity.BOOKED : "PAST";
    }

    /** Adresse sans la ville quand elle la répète (« Malabata, Tanger ») ; null si vide. */
    static String street(Annonce annonce) {
        if (annonce.getAddress() == null || annonce.getAddress().isBlank()) {
            return null;
        }
        String address = annonce.getAddress().trim();
        String city = annonce.getCity() == null ? "" : annonce.getCity().trim();
        if (city.isEmpty()) {
            return address;
        }
        if (address.equalsIgnoreCase(city)) {
            return null;
        }
        int cut = address.lastIndexOf(',');
        return cut > 0 && address.substring(cut + 1).trim().equalsIgnoreCase(city)
                ? address.substring(0, cut).trim()
                : address;
    }

    static String location(Annonce annonce) {
        List<String> parts = new ArrayList<>();
        if (street(annonce) != null) {
            parts.add(street(annonce));
        }
        if (annonce.getCity() != null && !annonce.getCity().isBlank()) {
            parts.add(annonce.getCity().trim());
        }
        return parts.isEmpty() ? annonce.getTitle() : String.join(", ", parts);
    }

    private String newToken() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ResponseStatusException bad(String code, String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, code + ": " + message);
    }

    /** Pour le service de confirmation. */
    Optional<AppointmentEntity> appointment(Long id) {
        return appointments.findById(id);
    }
}
