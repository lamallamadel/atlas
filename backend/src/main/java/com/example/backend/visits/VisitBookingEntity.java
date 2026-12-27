package com.example.backend.visits;

import com.example.backend.entity.BaseEntity;
import com.example.backend.security.DossierArchive;
import com.example.backend.security.DossierScope;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.Formula;
import org.hibernate.annotations.SQLRestriction;

/** Une visite réservée en ligne par un visiteur du portail, et son lien personnel. */
@Entity
@Table(name = "visit_booking")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
@Filter(
        name = DossierScope.FILTER,
        condition = DossierScope.CHILD_CONDITION,
        deduceAliasInjectionPoints = false)
@SQLRestriction(DossierArchive.CHILD)
public class VisitBookingEntity extends BaseEntity {

    public static final String BOOKED = "BOOKED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "annonce_id", nullable = false)
    private Long annonceId;

    @Column(name = "dossier_id", nullable = false)
    private Long dossierId;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @Column(name = "agent_id", nullable = false)
    private String agentId;

    @Column(name = "token", nullable = false, length = 64)
    private String token;

    /** Téléphone du visiteur, lu sur la fiche de la personne du dossier. */
    @Formula(
            "(SELECT l.phone FROM dossier d JOIN lead l ON l.id = d.lead_id WHERE d.id ="
                    + " dossier_id)")
    private String phone;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalDateTime endTime;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "lang", length = 8)
    private String lang;

    @Column(name = "confirmation_issue", length = 32)
    private String confirmationIssue;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Column(name = "slot_key", length = 320)
    private String slotKey;

    public Long getId() {
        return id;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    public void setAnnonceId(Long annonceId) {
        this.annonceId = annonceId;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public void setAppointmentId(Long appointmentId) {
        this.appointmentId = appointmentId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getLang() {
        return lang;
    }

    public void setLang(String lang) {
        this.lang = lang;
    }

    public String getConfirmationIssue() {
        return confirmationIssue;
    }

    public void setConfirmationIssue(String confirmationIssue) {
        this.confirmationIssue = confirmationIssue;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public void setCancelledAt(LocalDateTime cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getSlotKey() {
        return slotKey;
    }

    public void setSlotKey(String slotKey) {
        this.slotKey = slotKey;
    }
}
