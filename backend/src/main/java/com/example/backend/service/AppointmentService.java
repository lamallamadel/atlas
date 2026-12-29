package com.example.backend.service;

import com.example.backend.agenda.AgendaAccess;
import com.example.backend.agenda.AgendaConflicts;
import com.example.backend.agenda.AgendaRules;
import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.AppointmentMapper;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.dto.AppointmentUpdateRequest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.DossierStatus;
import com.example.backend.entity.enums.ReminderStrategy;
import com.example.backend.event.AppointmentCancelledEvent;
import com.example.backend.event.AppointmentCreatedEvent;
import com.example.backend.observability.MetricsService;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.security.AccessPolicy;
import com.example.backend.util.CurrentUser;
import com.example.backend.util.TenantContext;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.criteria.JoinType;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AppointmentService {

    private static final Logger logger = LoggerFactory.getLogger(AppointmentService.class);

    private static final Duration AGENT_NAMES_TTL = Duration.ofMinutes(5);

    /** Agence → (identifiant d'agent → nom), relu au plus toutes les 5 minutes. */
    private final Cache<String, Map<String, String>> agentNames =
            Caffeine.newBuilder().maximumSize(1_000).expireAfterWrite(AGENT_NAMES_TTL).build();

    private final AppointmentRepository appointmentRepository;
    private final AppointmentMapper appointmentMapper;
    private final MetricsService metricsService;
    private final ActivityService activityService;
    private final ApplicationEventPublisher eventPublisher;
    private final TeamDirectoryService teamDirectoryService;
    private final AgendaAccess access;
    private final AgendaConflicts conflicts;

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            AppointmentMapper appointmentMapper,
            MetricsService metricsService,
            ActivityService activityService,
            ApplicationEventPublisher eventPublisher,
            TeamDirectoryService teamDirectoryService,
            AgendaAccess access,
            AgendaConflicts conflicts) {
        this.appointmentRepository = appointmentRepository;
        this.teamDirectoryService = teamDirectoryService;
        this.appointmentMapper = appointmentMapper;
        this.metricsService = metricsService;
        this.activityService = activityService;
        this.eventPublisher = eventPublisher;
        this.access = access;
        this.conflicts = conflicts;
    }

    /** Règles d'agenda appliquées à une création. */
    private enum Rules {
        /** Un membre planifie : droits, dates, horaires et créneau libre. */
        MEMBER,
        /**
         * Visite réservée en ligne : créneau libre seulement, les horaires sont ceux du portail.
         */
        PORTAL,
        /** Propriétaire particulier : il n'a pas d'équipe. */
        OWNER
    }

    /** Un membre de l'agence planifie un rendez-vous, à l'écran ou par un assistant. */
    @Transactional
    public AppointmentResponse create(AppointmentCreateRequest request) {
        return create(request, Rules.MEMBER);
    }

    /** Visite réservée par un client sur le portail. */
    @Transactional
    public AppointmentResponse createFromPortal(AppointmentCreateRequest request) {
        return create(request, Rules.PORTAL);
    }

    /** Visite d'un propriétaire particulier. */
    @Transactional
    public AppointmentResponse createForOwner(AppointmentCreateRequest request) {
        return create(request, Rules.OWNER);
    }

    private AppointmentResponse create(AppointmentCreateRequest request, Rules rules) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        requirePastIfAbsent(request.getStatus(), request.getEndTime());
        AppointmentEntity appointment = appointmentMapper.toEntity(request);

        LocalDateTime now = LocalDateTime.now();
        appointment.setCreatedAt(now);
        appointment.setUpdatedAt(now);

        requireRemoteDetails(appointment, true);
        if (rules == Rules.MEMBER) {
            if (appointment.getAssignedTo() == null) {
                appointment.setAssignedTo(CurrentUser.id().orElse(null));
            }
            if (appointment.getAssignedTo() != null) {
                access.requirePlanFor(appointment.getAssignedTo());
            }
            AgendaRules.checkAppointment(
                    appointment.getStartTime(),
                    appointment.getEndTime(),
                    now,
                    outsideHoursAccepted(request.getConfirmOutsideHours()));
        }
        if (rules != Rules.OWNER) {
            requireFree(
                    appointment,
                    AgendaAccess.ownerOf(appointment),
                    appointment.getStartTime(),
                    appointment.getEndTime());
        }

        AppointmentEntity saved = appointmentRepository.save(appointment);
        metricsService.incrementAppointmentsCreated();

        if (saved.getStatus() == AppointmentStatus.SCHEDULED) {
            logAppointmentScheduledActivity(saved);
        }

        AppointmentResponse response = appointmentMapper.toResponse(saved);
        complete(orgId, List.of(saved), List.of(response));

        eventPublisher.publishEvent(new AppointmentCreatedEvent(this, saved, saved.getCreatedBy()));
        com.example.backend.publicapi.ApiEvents.emit(
                orgId,
                com.example.backend.publicapi.ApiEvent.APPOINTMENT_SCHEDULED,
                com.example.backend.publicapi.ApiEvents.appointment(saved));

        return response;
    }

    @Transactional(readOnly = true)
    public AppointmentResponse getById(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AppointmentEntity appointment =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Appointment not found with id: " + id));

        if (!orgId.equals(appointment.getOrgId())) {
            throw new EntityNotFoundException("Appointment not found with id: " + id);
        }

        AppointmentResponse response = appointmentMapper.toResponse(appointment);
        complete(orgId, List.of(appointment), List.of(response));
        return response;
    }

    @Transactional
    public AppointmentResponse update(Long id, AppointmentUpdateRequest request) {
        return update(id, request, true);
    }

    /** Dossier gagné ou perdu : ses visites à venir tombent, quel que soit l'agent. */
    @Transactional
    public AppointmentResponse updateCancelledByClosing(Long id) {
        AppointmentUpdateRequest cancel = new AppointmentUpdateRequest();
        cancel.setStatus(AppointmentStatus.CANCELLED);
        return update(id, cancel, false);
    }

    private AppointmentResponse update(Long id, AppointmentUpdateRequest request, boolean member) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AppointmentEntity appointment =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Appointment not found with id: " + id));

        if (!orgId.equals(appointment.getOrgId())) {
            throw new EntityNotFoundException("Appointment not found with id: " + id);
        }

        AppointmentStatus oldStatus = appointment.getStatus();

        if (member) {
            access.requireManage(AgendaAccess.ownerOf(appointment));
            checkMove(appointment, request);
        }
        requirePastIfAbsent(request.getStatus(), appointment.getEndTime());
        appointmentMapper.updateEntity(appointment, request);
        if (member) {
            requireRemoteDetails(appointment, Boolean.TRUE.equals(request.getInviteClient()));
            // Gardé ou modifié dans Atlas : il n'est plus « À confirmer » et revient dans l'agenda.
            appointment.setCalendarRemovedAt(null);
        }

        appointment.setUpdatedAt(LocalDateTime.now());
        AppointmentEntity updated = appointmentRepository.save(appointment);
        AppointmentResponse response = appointmentMapper.toResponse(updated);
        complete(orgId, List.of(updated), List.of(response));

        // Business metrics: completion & duration
        if (oldStatus != AppointmentStatus.COMPLETED
                && updated.getStatus() == AppointmentStatus.COMPLETED) {
            metricsService.incrementAppointmentsCompleted();
            metricsService.recordAppointmentDurationSeconds(
                    java.time.Duration.between(updated.getStartTime(), updated.getEndTime())
                            .getSeconds());
            logAppointmentCompletedActivity(updated);
        } else if (oldStatus != AppointmentStatus.SCHEDULED
                && updated.getStatus() == AppointmentStatus.SCHEDULED) {
            logAppointmentScheduledActivity(updated);
        }

        boolean absent = updated.getStatus() == AppointmentStatus.NO_SHOW;
        if (absent != (oldStatus == AppointmentStatus.NO_SHOW)) {
            eventPublisher.publishEvent(new AppointmentNoShowEvent(updated.getId(), absent));
            if (absent) {
                logAppointmentNoShowActivity(updated);
            }
        }

        if (oldStatus != AppointmentStatus.CANCELLED
                && updated.getStatus() == AppointmentStatus.CANCELLED) {
            eventPublisher.publishEvent(new AppointmentCancelledEvent(updated.getId(), orgId));
            com.example.backend.publicapi.ApiEvents.emit(
                    orgId,
                    com.example.backend.publicapi.ApiEvent.APPOINTMENT_CANCELLED,
                    com.example.backend.publicapi.ApiEvents.appointment(updated));
        } else {
            com.example.backend.publicapi.ApiEvents.emit(
                    orgId,
                    com.example.backend.publicapi.ApiEvent.APPOINTMENT_UPDATED,
                    com.example.backend.publicapi.ApiEvents.appointment(updated));
        }

        return response;
    }

    /**
     * Les règles de date ne valent que si l'heure, le membre ou l'annulation changent : noter un
     * résultat sur un rendez-vous d'avant ces règles reste possible.
     */
    private void checkMove(AppointmentEntity a, AppointmentUpdateRequest request) {
        // L'écran ne connaît que les minutes : la même minute garde l'heure enregistrée.
        if (request.getStartTime() != null
                && sameMinute(request.getStartTime(), a.getStartTime())) {
            request.setStartTime(a.getStartTime());
        }
        if (request.getEndTime() != null && sameMinute(request.getEndTime(), a.getEndTime())) {
            request.setEndTime(a.getEndTime());
        }
        LocalDateTime start = or(request.getStartTime(), a.getStartTime());
        LocalDateTime end = or(request.getEndTime(), a.getEndTime());
        AppointmentStatus status = or(request.getStatus(), a.getStatus());
        String member = or(request.getAssignedTo(), a.getAssignedTo());
        if (member != null && member.isBlank()) {
            member = null;
        }
        // Sans agent désigné, il revient à celui du dossier, sinon à son auteur.
        String owner =
                AgendaAccess.ownerOf(
                        member,
                        a.getDossier() == null ? null : a.getDossier().getAssignedTo(),
                        a.getCreatedBy());
        boolean moved = !start.equals(a.getStartTime()) || !end.equals(a.getEndTime());
        boolean handedOver = owner != null && !owner.equals(AgendaAccess.ownerOf(a));
        boolean reopened =
                AppointmentStatus.PLANNED.contains(status)
                        && !AppointmentStatus.PLANNED.contains(a.getStatus());
        if (handedOver) {
            access.requirePlanFor(owner);
        }
        LocalDateTime now = LocalDateTime.now();
        if (moved && a.getEndTime().isBefore(now)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_PAST: ce rendez-vous a déjà eu lieu, son heure ne change plus. Créez-en"
                            + " un nouveau.");
        }
        if (status == AppointmentStatus.CANCELLED || !(moved || handedOver || reopened)) {
            return;
        }
        AgendaRules.checkAppointment(
                start, end, now, outsideHoursAccepted(request.getConfirmOutsideHours()));
        requireFree(a, owner, start, end);
    }

    private void requireFree(
            AppointmentEntity a, String owner, LocalDateTime start, LocalDateTime end) {
        if (a.getDossier().getStatus() == DossierStatus.LOST) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AGENDA_DOSSIER_LOST: ce dossier est perdu. Si le client revient, créez-lui un"
                            + " nouveau dossier.");
        }
        conflicts.lock(a.getOrgId());
        conflicts.requireMemberFree(a.getOrgId(), owner, start, end, a.getId(), null);
        conflicts.requireClientFree(a.getOrgId(), a.getDossier().getId(), start, end, a.getId());
    }

    /** Lien tapé en https seulement ; client invité seulement avec son e-mail (SF-16). */
    private static void requireRemoteDetails(AppointmentEntity a, boolean inviteAsked) {
        if (a.getMeetingUrl() != null && !a.getMeetingUrl().startsWith("https://")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_MEETING_URL: le lien de visioconférence doit commencer par https://.");
        }
        String email = a.getDossier() == null ? null : a.getDossier().getLeadEmail();
        if (inviteAsked && a.isInviteClient() && (email == null || email.isBlank())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_CLIENT_EMAIL: ajoutez l'e-mail du client pour l'inviter.");
        }
    }

    /**
     * SF-16, EX-AGD-008 : le membre a déplacé l'événement dans son agenda. Les règles de l'agenda
     * valent comme à l'écran (heures, 3 mois, chevauchement du membre ou du client), sans
     * utilisateur connecté : renvoie le code du refus ({@code AGENDA_CONFLICT}…), ou {@code null}
     * quand le rendez-vous a pris le nouveau créneau. Un horaire inhabituel demande la direction :
     * il est refusé ici.
     */
    @Transactional
    public String moveFromCalendar(AppointmentEntity a, LocalDateTime start, LocalDateTime end) {
        if (start.equals(a.getStartTime()) && end.equals(a.getEndTime())) {
            return null;
        }
        try {
            AgendaRules.checkAppointment(start, end, LocalDateTime.now(), false);
            requireFree(a, AgendaAccess.ownerOf(a), start, end);
        } catch (ResponseStatusException refused) {
            String reason = refused.getReason() == null ? "" : refused.getReason();
            int colon = reason.indexOf(':');
            return colon > 0 ? reason.substring(0, colon) : "AGENDA_REFUSED";
        }
        LocalDateTime before = a.getStartTime();
        a.setStartTime(start);
        a.setEndTime(end);
        a.setUpdatedAt(LocalDateTime.now());
        AppointmentEntity saved = appointmentRepository.save(a);
        if (activityService != null && saved.getDossier() != null) {
            activityService.logActivity(
                    saved.getDossier().getId(),
                    ActivityType.APPOINTMENT_MOVED_IN_CALENDAR,
                    "Rendez-vous déplacé depuis l’agenda de l’agent",
                    Map.of(
                            "appointmentId", saved.getId(),
                            "previousStartTime", before.toString(),
                            "startTime", start.toString(),
                            "endTime", end.toString()));
        }
        com.example.backend.publicapi.ApiEvents.emit(
                saved.getOrgId(),
                com.example.backend.publicapi.ApiEvent.APPOINTMENT_UPDATED,
                com.example.backend.publicapi.ApiEvents.appointment(saved));
        return null;
    }

    /** SF-16, EX-AGD-009 : supprimé dans l'agenda, le rendez-vous reste mais « À confirmer ». */
    @Transactional
    public void removedFromCalendar(AppointmentEntity a, LocalDateTime at) {
        a.setCalendarRemovedAt(at);
        appointmentRepository.save(a);
        if (activityService != null && a.getDossier() != null) {
            activityService.logActivity(
                    a.getDossier().getId(),
                    ActivityType.APPOINTMENT_REMOVED_IN_CALENDAR,
                    "Rendez-vous retiré de l’agenda de l’agent : à confirmer",
                    Map.of("appointmentId", a.getId()));
        }
    }

    /** « Absent » se constate : jamais avant la fin du rendez-vous. */
    private static void requirePastIfAbsent(AppointmentStatus asked, LocalDateTime end) {
        if (asked == AppointmentStatus.NO_SHOW
                && (end == null || end.isAfter(LocalDateTime.now()))) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "AGENDA_NOT_PAST: l'absence du client se note une fois le rendez-vous passé.");
        }
    }

    /** Seule la direction peut confirmer un horaire inhabituel. */
    private static boolean outsideHoursAccepted(Boolean confirmed) {
        return Boolean.TRUE.equals(confirmed) && AccessPolicy.isManagerOrAdmin();
    }

    private static <T> T or(T asked, T current) {
        return asked != null ? asked : current;
    }

    private static boolean sameMinute(LocalDateTime a, LocalDateTime b) {
        return a.truncatedTo(ChronoUnit.MINUTES).equals(b.truncatedTo(ChronoUnit.MINUTES));
    }

    @Transactional
    public void delete(Long id) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AppointmentEntity appointment =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Appointment not found with id: " + id));

        if (!orgId.equals(appointment.getOrgId())) {
            throw new EntityNotFoundException("Appointment not found with id: " + id);
        }

        access.requireManage(AgendaAccess.ownerOf(appointment));
        eventPublisher.publishEvent(new AppointmentCancelledEvent(appointment.getId(), orgId));
        java.util.Map<String, Object> cancelled =
                com.example.backend.publicapi.ApiEvents.appointment(appointment);
        cancelled.put("status", AppointmentStatus.CANCELLED.name());
        com.example.backend.publicapi.ApiEvents.emit(
                orgId, com.example.backend.publicapi.ApiEvent.APPOINTMENT_CANCELLED, cancelled);
        appointmentRepository.delete(appointment);
    }

    /**
     * Avec un dossier : tous ses rendez-vous, car qui ouvre le dossier doit pouvoir répondre au
     * client. Sans dossier : seulement ceux que le membre a le droit de lire en entier.
     */
    @Transactional(readOnly = true)
    public Page<AppointmentResponse> listByDossier(
            Long dossierId,
            LocalDateTime fromDate,
            LocalDateTime toDate,
            String assignedTo,
            AppointmentStatus status,
            Pageable pageable) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        Specification<AppointmentEntity> spec =
                Specification.where((root, query, cb) -> cb.equal(root.get("orgId"), orgId));

        if (dossierId != null) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.equal(root.get("dossier").get("id"), dossierId));
        } else {
            spec = spec.and(readableOnly(orgId));
        }

        if (fromDate != null) {
            spec =
                    spec.and(
                            (root, query, cb) ->
                                    cb.greaterThanOrEqualTo(root.get("startTime"), fromDate));
        }

        if (toDate != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("endTime"), toDate));
        }

        if (assignedTo != null && !assignedTo.trim().isEmpty()) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("assignedTo"), assignedTo));
        }

        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }

        Page<AppointmentEntity> appointments = appointmentRepository.findAll(spec, pageable);
        Page<AppointmentResponse> responses = appointments.map(appointmentMapper::toResponse);
        complete(orgId, appointments.getContent(), responses.getContent());
        return responses;
    }

    /** Rendez-vous de la période que le membre lit en entier, tous statuts. */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> readable(LocalDateTime from, LocalDateTime to) {
        String orgId = TenantContext.getOrgId();
        Specification<AppointmentEntity> spec =
                Specification.<AppointmentEntity>where(
                                (root, query, cb) -> cb.equal(root.get("orgId"), orgId))
                        .and((root, query, cb) -> cb.lessThan(root.get("startTime"), to))
                        .and((root, query, cb) -> cb.greaterThan(root.get("endTime"), from))
                        .and(readableOnly(orgId));
        List<AppointmentEntity> found =
                appointmentRepository.findAll(spec, Pageable.unpaged()).getContent();
        List<AppointmentResponse> responses =
                found.stream().map(appointmentMapper::toResponse).toList();
        complete(orgId, found, responses);
        return responses;
    }

    private Specification<AppointmentEntity> readableOnly(String orgId) {
        Optional<Set<String>> owners = access.readable(conflicts.owners(orgId));
        return (root, query, cb) -> {
            if (owners.isEmpty()) {
                return cb.conjunction();
            }
            var dossier = root.join("dossier", JoinType.LEFT);
            var owner =
                    cb.<String>coalesce()
                            .value(cb.nullif(root.<String>get("assignedTo"), ""))
                            .value(cb.nullif(dossier.<String>get("assignedTo"), ""))
                            .value(root.<String>get("createdBy"));
            return owners.get().isEmpty()
                    ? cb.isNull(owner)
                    : cb.or(cb.isNull(owner), owner.in(owners.get()));
        };
    }

    private void complete(
            String orgId, List<AppointmentEntity> rows, List<AppointmentResponse> responses) {
        for (int i = 0; i < rows.size(); i++) {
            String owner = AgendaAccess.ownerOf(rows.get(i));
            responses.get(i).setOwnerId(owner);
            responses.get(i).setEditable(access.canManage(owner));
        }
        withAgentNames(orgId, responses);
    }

    /**
     * Nom des agents que le dossier ne donne pas (rendez-vous confié à un autre agent que celui du
     * dossier). L'annuaire (Keycloak) est lu au plus une fois toutes les {@link #AGENT_NAMES_TTL}
     * par agence : un agent parti ou inconnu ne relance pas la lecture à chaque affichage.
     */
    private void withAgentNames(String orgId, List<AppointmentResponse> responses) {
        if (responses.stream()
                .noneMatch(r -> r.getAssignedTo() != null && r.getAssignedToName() == null)) {
            return;
        }
        Map<String, String> names = agentNames.get(orgId, this::readAgentNames);
        for (AppointmentResponse r : responses) {
            if (r.getAssignedTo() != null && r.getAssignedToName() == null) {
                r.setAssignedToName(names.get(r.getAssignedTo()));
            }
        }
    }

    private Map<String, String> readAgentNames(String orgId) {
        Map<String, String> names = new HashMap<>();
        for (var member : teamDirectoryService.team(orgId, true).members()) {
            if (member.userId() != null && member.name() != null) {
                names.put(member.userId(), member.name());
            }
        }
        return names;
    }

    private void logAppointmentScheduledActivity(AppointmentEntity appointment) {
        if (activityService != null && appointment.getDossier() != null) {
            try {
                String description =
                        String.format("Appointment scheduled for %s", appointment.getStartTime());
                if (appointment.getLocation() != null
                        && !appointment.getLocation().trim().isEmpty()) {
                    description += " at " + appointment.getLocation();
                }

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("appointmentId", appointment.getId());
                metadata.put("status", appointment.getStatus().name());
                metadata.put("startTime", appointment.getStartTime().toString());
                metadata.put("endTime", appointment.getEndTime().toString());
                if (appointment.getLocation() != null) {
                    metadata.put("location", appointment.getLocation());
                }
                if (appointment.getAssignedTo() != null) {
                    metadata.put("assignedTo", appointment.getAssignedTo());
                }
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        appointment.getDossier().getId(),
                        ActivityType.APPOINTMENT_SCHEDULED,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log APPOINTMENT_SCHEDULED activity for appointment {}: {}",
                        appointment.getId(),
                        e.getMessage(),
                        e);
            }
        }
    }

    private void logAppointmentNoShowActivity(AppointmentEntity appointment) {
        if (activityService == null || appointment.getDossier() == null) {
            return;
        }
        activityService.logActivity(
                appointment.getDossier().getId(),
                ActivityType.APPOINTMENT_NO_SHOW,
                "Le client n'est pas venu au rendez-vous",
                Map.of("appointmentId", appointment.getId()));
    }

    private void logAppointmentCompletedActivity(AppointmentEntity appointment) {
        if (activityService != null && appointment.getDossier() != null) {
            try {
                String description =
                        String.format(
                                "Appointment completed at %s",
                                appointment.getLocation() != null
                                        ? appointment.getLocation()
                                        : "location not specified");

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("appointmentId", appointment.getId());
                metadata.put("status", appointment.getStatus().name());
                metadata.put("startTime", appointment.getStartTime().toString());
                metadata.put("endTime", appointment.getEndTime().toString());
                if (appointment.getLocation() != null) {
                    metadata.put("location", appointment.getLocation());
                }
                if (appointment.getAssignedTo() != null) {
                    metadata.put("assignedTo", appointment.getAssignedTo());
                }
                if (appointment.getNotes() != null) {
                    metadata.put("notes", appointment.getNotes());
                }
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        appointment.getDossier().getId(),
                        ActivityType.APPOINTMENT_COMPLETED,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log APPOINTMENT_COMPLETED activity for appointment {}: {}",
                        appointment.getId(),
                        e.getMessage(),
                        e);
            }
        }
    }

    @Transactional
    public AppointmentResponse updateReminderStrategy(Long id, ReminderStrategy strategy) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AppointmentEntity appointment =
                appointmentRepository
                        .findById(id)
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Appointment not found with id: " + id));

        if (!orgId.equals(appointment.getOrgId())) {
            throw new EntityNotFoundException("Appointment not found with id: " + id);
        }

        access.requireManage(AgendaAccess.ownerOf(appointment));
        appointment.setReminderStrategy(strategy);
        appointment.setUpdatedAt(LocalDateTime.now());

        AppointmentEntity updated = appointmentRepository.save(appointment);

        logger.info(
                "Reminder strategy updated for appointment {} to {}",
                appointment.getId(),
                strategy);

        if (activityService != null && appointment.getDossier() != null) {
            try {
                String description =
                        String.format("Reminder strategy changed to %s", strategy.name());

                Map<String, Object> metadata = new HashMap<>();
                metadata.put("appointmentId", appointment.getId());
                metadata.put("reminderStrategy", strategy.name());
                metadata.put("timestamp", LocalDateTime.now().toString());

                activityService.logActivity(
                        appointment.getDossier().getId(),
                        ActivityType.STATUS_CHANGE,
                        description,
                        metadata);
            } catch (Exception e) {
                logger.warn(
                        "Failed to log reminder strategy change activity for appointment {}: {}",
                        appointment.getId(),
                        e.getMessage(),
                        e);
            }
        }

        AppointmentResponse response = appointmentMapper.toResponse(updated);
        complete(orgId, List.of(updated), List.of(response));
        return response;
    }
}
