package com.example.backend.platform;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** Demande d'ouverture d'une agence, déposée depuis la page d'inscription. */
@Entity
@Table(name = "agency_request")
public class AgencyRequestEntity {

    public enum Status {
        PENDING,
        ACCEPTED,
        REJECTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "agency_name", nullable = false)
    private String agencyName;

    @Column(name = "city", nullable = false, length = 120)
    private String city;

    @Column(name = "first_name", nullable = false, length = 120)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 120)
    private String lastName;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "phone", nullable = false, length = 32)
    private String phone;

    @Column(name = "team_size", length = 50)
    private String teamSize;

    @Column(name = "message", length = 2000)
    private String message;

    @Column(name = "consent_text", nullable = false, length = 500)
    private String consentText;

    @Column(name = "consent_at", nullable = false)
    private LocalDateTime consentAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private Status status = Status.PENDING;

    @Column(name = "decision_note", length = 500)
    private String decisionNote;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decided_by")
    private String decidedBy;

    /** Agence créée en acceptant la demande. */
    @Column(name = "org_id")
    private String orgId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected AgencyRequestEntity() {}

    AgencyRequestEntity(
            String agencyName,
            String city,
            String firstName,
            String lastName,
            String email,
            String phone,
            String teamSize,
            String message,
            String consentText,
            LocalDateTime now) {
        this.agencyName = agencyName;
        this.city = city;
        this.firstName = firstName;
        this.lastName = lastName;
        this.email = email;
        this.phone = phone;
        this.teamSize = teamSize;
        this.message = message;
        this.consentText = consentText;
        this.consentAt = now;
        this.createdAt = now;
    }

    void decide(Status decision, String note, String orgId, String by) {
        this.status = decision;
        this.decisionNote = note;
        this.orgId = orgId;
        this.decidedBy = by;
        this.decidedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public String getAgencyName() {
        return agencyName;
    }

    public String getCity() {
        return city;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getTeamSize() {
        return teamSize;
    }

    public String getMessage() {
        return message;
    }

    public String getConsentText() {
        return consentText;
    }

    public LocalDateTime getConsentAt() {
        return consentAt;
    }

    public Status getStatus() {
        return status;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public LocalDateTime getDecidedAt() {
        return decidedAt;
    }

    public String getDecidedBy() {
        return decidedBy;
    }

    public String getOrgId() {
        return orgId;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
