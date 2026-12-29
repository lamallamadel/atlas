package com.example.backend.dto;

import com.example.backend.entity.AppointmentEntity;
import com.example.backend.entity.Dossier;
import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.repository.DossierRepository;
import com.example.backend.util.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Component;

@Component
public class AppointmentMapper {

    private final DossierRepository dossierRepository;

    public AppointmentMapper(DossierRepository dossierRepository) {
        this.dossierRepository = dossierRepository;
    }

    public AppointmentEntity toEntity(AppointmentCreateRequest request) {
        AppointmentEntity appointment = new AppointmentEntity();

        String orgId = TenantContext.getOrgId();
        if (orgId == null) {
            throw new IllegalStateException("Organization ID not found in context");
        }
        appointment.setOrgId(orgId);

        Dossier dossier =
                dossierRepository
                        .findById(request.getDossierId())
                        .orElseThrow(
                                () ->
                                        new EntityNotFoundException(
                                                "Dossier not found with id: "
                                                        + request.getDossierId()));

        if (!orgId.equals(dossier.getOrgId())) {
            throw new EntityNotFoundException(
                    "Dossier not found with id: " + request.getDossierId());
        }

        appointment.setDossier(dossier);
        appointment.setStartTime(request.getStartTime());
        appointment.setEndTime(request.getEndTime());
        appointment.setLocation(request.getLocation());
        appointment.setAssignedTo(blankToNull(request.getAssignedTo()));
        appointment.setNotes(request.getNotes());
        appointment.setStatus(
                request.getStatus() != null ? request.getStatus() : AppointmentStatus.SCHEDULED);
        appointment.setReminderChannels(request.getReminderChannels());
        appointment.setTemplateCode(request.getTemplateCode());
        appointment.setReminderStrategy(request.getReminderStrategy());
        applyRemote(
                appointment,
                request.getRemote(),
                request.getMeetingUrl(),
                request.getInviteClient());

        if (request.getLocale() != null && !request.getLocale().trim().isEmpty()) {
            dossier.setLocale(request.getLocale());
            dossierRepository.save(dossier);
        }

        return appointment;
    }

    public void updateEntity(AppointmentEntity appointment, AppointmentUpdateRequest request) {
        if (request.getStartTime() != null) {
            appointment.setStartTime(request.getStartTime());
        }
        if (request.getEndTime() != null) {
            appointment.setEndTime(request.getEndTime());
        }
        if (request.getLocation() != null) {
            appointment.setLocation(request.getLocation());
        }
        if (request.getAssignedTo() != null) {
            // Chaîne vide = « Non assigné » : on retire l'agent (null = champ non modifié).
            appointment.setAssignedTo(blankToNull(request.getAssignedTo()));
        }
        if (request.getNotes() != null) {
            appointment.setNotes(request.getNotes());
        }
        if (request.getStatus() != null) {
            appointment.setStatus(request.getStatus());
        }
        if (request.getReminderChannels() != null) {
            appointment.setReminderChannels(request.getReminderChannels());
        }
        if (request.getTemplateCode() != null) {
            appointment.setTemplateCode(request.getTemplateCode());
        }
        if (request.getReminderStrategy() != null) {
            appointment.setReminderStrategy(request.getReminderStrategy());
        }
        applyRemote(
                appointment,
                request.getRemote(),
                request.getMeetingUrl(),
                request.getInviteClient());
    }

    /**
     * À distance, lien et invitation (SF-16). {@code null} = inchangé. Ne plus être à distance
     * retire le lien ; un lien tapé remplace celui de l'agenda ; vide, l'agenda en recrée un.
     */
    static void applyRemote(
            AppointmentEntity a, Boolean remote, String meetingUrl, Boolean inviteClient) {
        if (remote != null && remote != a.isRemote()) {
            a.setRemote(remote);
            a.setMeetingUrl(null);
            a.setMeetingLinkUnavailable(false);
        }
        if (meetingUrl != null && a.isRemote()) {
            a.setMeetingUrl(blankToNull(meetingUrl.trim()));
            a.setMeetingLinkUnavailable(false);
        }
        if (inviteClient != null) {
            a.setInviteClient(inviteClient);
        }
    }

    public AppointmentResponse toResponse(AppointmentEntity appointment) {
        AppointmentResponse response = new AppointmentResponse();
        response.setId(appointment.getId());
        response.setOrgId(appointment.getOrgId());
        Dossier dossier = appointment.getDossier();
        response.setDossierId(dossier != null ? dossier.getId() : null);
        if (dossier != null) {
            response.setLeadName(dossier.getLeadName());
            // Le plus souvent, l'agent du rendez-vous est celui du dossier : son nom y est déjà.
            if (appointment.getAssignedTo() != null
                    && appointment.getAssignedTo().equals(dossier.getAssignedTo())) {
                response.setAssignedToName(dossier.getAssignedToName());
            }
        }
        response.setStartTime(appointment.getStartTime());
        response.setEndTime(appointment.getEndTime());
        response.setLocation(appointment.getLocation());
        response.setAssignedTo(blankToNull(appointment.getAssignedTo()));
        response.setNotes(appointment.getNotes());
        response.setStatus(appointment.getStatus());
        response.setCreatedAt(appointment.getCreatedAt());
        response.setUpdatedAt(appointment.getUpdatedAt());
        response.setCreatedBy(appointment.getCreatedBy());
        response.setUpdatedBy(appointment.getUpdatedBy());
        response.setReminderChannels(appointment.getReminderChannels());
        response.setTemplateCode(appointment.getTemplateCode());
        response.setReminderStrategy(appointment.getReminderStrategy());
        response.setRemote(appointment.isRemote());
        response.setMeetingUrl(appointment.getMeetingUrl());
        response.setMeetingLinkUnavailable(appointment.isMeetingLinkUnavailable());
        response.setInviteClient(appointment.isInviteClient());
        response.setClientEmailKnown(
                dossier != null
                        && dossier.getLeadEmail() != null
                        && !dossier.getLeadEmail().isBlank());
        response.setCalendarRemovedAt(appointment.getCalendarRemovedAt());
        return response;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
