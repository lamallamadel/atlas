package com.example.backend.calendar;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import org.hibernate.annotations.Filter;

/**
 * Rendez-vous ou réunion Atlas poussé dans l'agenda externe (identifiant de l'événement, contenu
 * envoyé).
 */
@Entity
@Table(name = "calendar_event_link")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class CalendarEventLink extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Connexion du socle des intégrations ({@code integration_connection}). */
    @Column(name = "integration_connection_id", nullable = false)
    private Long connectionId;

    /** Nul quand l'événement vient d'une réunion. */
    @Column(name = "appointment_id")
    private Long appointmentId;

    /** Nul quand l'événement vient d'un rendez-vous. */
    @Column(name = "meeting_id")
    private Long meetingId;

    @Column(name = "external_id", nullable = false, length = 1024)
    private String externalId;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    /**
     * Version de l'événement chez l'éditeur après le dernier envoi ou la dernière relecture (etag
     * Google, changeKey Microsoft) ; une autre valeur veut dire « modifié dans l'agenda » (V261).
     */
    @Column(name = "external_etag", length = 255)
    private String externalEtag;

    public Long getId() {
        return id;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public void setConnectionId(Long v) {
        this.connectionId = v;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public void setAppointmentId(Long v) {
        this.appointmentId = v;
    }

    public Long getMeetingId() {
        return meetingId;
    }

    public void setMeetingId(Long v) {
        this.meetingId = v;
    }

    public String getExternalId() {
        return externalId;
    }

    public void setExternalId(String v) {
        this.externalId = v;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String v) {
        this.contentHash = v;
    }

    public String getExternalEtag() {
        return externalEtag;
    }

    public void setExternalEtag(String v) {
        this.externalEtag = v;
    }
}
