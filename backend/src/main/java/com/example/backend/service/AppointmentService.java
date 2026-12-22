package com.example.backend.service;

import com.example.backend.dto.AppointmentCreateRequest;
import com.example.backend.dto.AppointmentMapper;
import com.example.backend.dto.AppointmentResponse;
import com.example.backend.dto.AppointmentUpdateRequest;
import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.enums.ActivityType;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ReminderStrategy;
import com.example.backend.event.AppointmentCancelledEvent;
import com.example.backend.event.AppointmentCompletedEvent;
import com.example.backend.event.AppointmentCreatedEvent;
import com.example.backend.observability.MetricsService;
import com.example.backend.repository.AppointmentRepository;
import com.example.backend.util.TenantContext;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.persistence.EntityNotFoundException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    public AppointmentService(
            AppointmentRepository appointmentRepository,
            AppointmentMapper appointmentMapper,
            MetricsService metricsService,
            ActivityService activityService,
            ApplicationEventPublisher eventPublisher,
            TeamDirectoryService teamDirectoryService) {
        this.appointmentRepository = appointmentRepository;
        this.teamDirectoryService = teamDirectoryService;
        this.appointmentMapper = appointmentMapper;
        this.metricsService = metricsService;
        this.activityService = activityService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public AppointmentResponse create(AppointmentCreateRequest request) {
        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }

        AppointmentEntity appointment = appointmentMapper.toEntity(request);

        LocalDateTime now = LocalDateTime.now();
        appointment.setCreatedAt(now);
        appointment.setUpdatedAt(now);

        List<String> warnings =
                checkOverlappingAppointments(
                        appointment.getAssignedTo(),
                        appointment.getStartTime(),
                        appointment.getEndTime(),
                        null);

        AppointmentEntity saved = appointmentRepository.save(appointment);
        metricsService.incrementAppointmentsCreated();

        if (saved.getStatus() == AppointmentStatus.SCHEDULED) {
            logAppointmentScheduledActivity(saved);
        }

        AppointmentResponse response = appointmentMapper.toResponse(saved);
        withAgentNames(orgId, List.of(response));

        if (!warnings.isEmpty()) {
            response.setWarnings(warnings);
        }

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
        withAgentNames(orgId, List.of(response));
        return response;
    }

    @Transactional
    public AppointmentResponse update(Long id, AppointmentUpdateRequest request) {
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

        appointmentMapper.updateEntity(appointment, request);

        LocalDateTime startTime = appointment.getStartTime();
        LocalDateTime endTime = appointment.getEndTime();
        String assignedTo = appointment.getAssignedTo();

        List<String> warnings = checkOverlappingAppointments(assignedTo, startTime, endTime, id);

        appointment.setUpdatedAt(LocalDateTime.now());
        AppointmentEntity updated = appointmentRepository.save(appointment);
        AppointmentResponse response = appointmentMapper.toResponse(updated);
        withAgentNames(orgId, List.of(response));

        // Business metrics: completion & duration
        if (oldStatus != AppointmentStatus.COMPLETED
                && updated.getStatus() == AppointmentStatus.COMPLETED) {
            metricsService.incrementAppointmentsCompleted();
            metricsService.recordAppointmentDurationSeconds(
                    java.time.Duration.between(updated.getStartTime(), updated.getEndTime())
                            .getSeconds());
            logAppointmentCompletedActivity(updated);
            eventPublisher.publishEvent(
                    new AppointmentCompletedEvent(this, updated, updated.getUpdatedBy()));
        } else if (oldStatus != AppointmentStatus.SCHEDULED
                && updated.getStatus() == AppointmentStatus.SCHEDULED) {
            logAppointmentScheduledActivity(updated);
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

        if (!warnings.isEmpty()) {
            response.setWarnings(warnings);
        }

        return response;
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

        eventPublisher.publishEvent(new AppointmentCancelledEvent(appointment.getId(), orgId));
        java.util.Map<String, Object> cancelled =
                com.example.backend.publicapi.ApiEvents.appointment(appointment);
        cancelled.put("status", AppointmentStatus.CANCELLED.name());
        com.example.backend.publicapi.ApiEvents.emit(
                orgId, com.example.backend.publicapi.ApiEvent.APPOINTMENT_CANCELLED, cancelled);
        appointmentRepository.delete(appointment);
    }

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
        withAgentNames(orgId, responses.getContent());
        return responses;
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

    private List<String> checkOverlappingAppointments(
            String assignedTo, LocalDateTime startTime, LocalDateTime endTime, Long excludeId) {
        List<String> warnings = new ArrayList<>();

        if (assignedTo == null || assignedTo.trim().isEmpty()) {
            return warnings;
        }

        Long excludeIdToUse = excludeId != null ? excludeId : -1L;

        List<AppointmentEntity> overlapping =
                appointmentRepository.findOverlappingAppointments(
                        assignedTo, startTime, endTime, excludeIdToUse);

        if (!overlapping.isEmpty()) {
            warnings.add(
                    overlapping.size() == 1
                            ? "Ce rendez-vous en chevauche un autre du même agent."
                            : "Ce rendez-vous en chevauche "
                                    + overlapping.size()
                                    + " autres du même agent.");
        }

        return warnings;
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
        withAgentNames(orgId, List.of(response));
        return response;
    }
}
