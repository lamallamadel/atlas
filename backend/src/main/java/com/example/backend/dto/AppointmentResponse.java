package com.example.backend.dto;

import com.example.backend.entity.enums.AppointmentStatus;
import com.example.backend.entity.enums.ReminderStrategy;
import java.time.LocalDateTime;
import java.util.List;

public class AppointmentResponse {

    private Long id;
    private String orgId;
    private Long dossierId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String location;
    private String assignedTo;

    /** Nom de l'agent assigné, quand il est connu (sinon l'écran montre {@code assignedTo}). */
    private String assignedToName;

    /** Nom du client du dossier, pour titrer le rendez-vous dans l'agenda. */
    private String leadName;

    private String notes;
    private AppointmentStatus status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private List<String> warnings;
    private List<String> reminderChannels;
    private String templateCode;
    private ReminderStrategy reminderStrategy;

    /** Membre dont c'est l'agenda : l'agent, sinon celui du dossier, sinon l'auteur. */
    private String ownerId;

    /** Le membre connecté peut le modifier ou l'annuler. */
    private Boolean editable;

    /** « À distance » (SF-16). */
    private boolean remote;

    /** Lien Meet, Teams ou tapé par l'agent. */
    private String meetingUrl;

    /** L'agenda relié n'a pas pu créer de lien : l'agent en ajoute un lui-même. */
    private boolean meetingLinkUnavailable;

    /** Le client est invité à l'événement de l'agenda. */
    private boolean inviteClient;

    /** Le client a une adresse e-mail : « Inviter le client » est possible. */
    private boolean clientEmailKnown;

    /** Supprimé dans l'agenda du membre : « À confirmer » (EX-AGD-009). */
    private LocalDateTime calendarRemovedAt;

    public AppointmentResponse() {}

    public String getOwnerId() {
        return ownerId;
    }

    public void setOwnerId(String ownerId) {
        this.ownerId = ownerId;
    }

    public Boolean getEditable() {
        return editable;
    }

    public void setEditable(Boolean editable) {
        this.editable = editable;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getOrgId() {
        return orgId;
    }

    public void setOrgId(String orgId) {
        this.orgId = orgId;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalDateTime startTime) {
        this.startTime = startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalDateTime endTime) {
        this.endTime = endTime;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(String assignedTo) {
        this.assignedTo = assignedTo;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public void setStatus(AppointmentStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }

    public List<String> getReminderChannels() {
        return reminderChannels;
    }

    public void setReminderChannels(List<String> reminderChannels) {
        this.reminderChannels = reminderChannels;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public ReminderStrategy getReminderStrategy() {
        return reminderStrategy;
    }

    public void setReminderStrategy(ReminderStrategy reminderStrategy) {
        this.reminderStrategy = reminderStrategy;
    }

    public String getAssignedToName() {
        return assignedToName;
    }

    public void setAssignedToName(String assignedToName) {
        this.assignedToName = assignedToName;
    }

    public String getLeadName() {
        return leadName;
    }

    public void setLeadName(String leadName) {
        this.leadName = leadName;
    }

    public boolean isRemote() {
        return remote;
    }

    public void setRemote(boolean remote) {
        this.remote = remote;
    }

    public String getMeetingUrl() {
        return meetingUrl;
    }

    public void setMeetingUrl(String meetingUrl) {
        this.meetingUrl = meetingUrl;
    }

    public boolean isMeetingLinkUnavailable() {
        return meetingLinkUnavailable;
    }

    public void setMeetingLinkUnavailable(boolean meetingLinkUnavailable) {
        this.meetingLinkUnavailable = meetingLinkUnavailable;
    }

    public boolean isInviteClient() {
        return inviteClient;
    }

    public void setInviteClient(boolean inviteClient) {
        this.inviteClient = inviteClient;
    }

    public boolean isClientEmailKnown() {
        return clientEmailKnown;
    }

    public void setClientEmailKnown(boolean clientEmailKnown) {
        this.clientEmailKnown = clientEmailKnown;
    }

    public LocalDateTime getCalendarRemovedAt() {
        return calendarRemovedAt;
    }

    public void setCalendarRemovedAt(LocalDateTime calendarRemovedAt) {
        this.calendarRemovedAt = calendarRemovedAt;
    }
}
