package com.example.backend.integrations.contacts;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Contact Atlas suivi dans le carnet d'un compte relié (SF-18, EX-CTC-007, 008). {@code
 * syncedPhone} et {@code syncedEmail} sont les dernières valeurs lues chez l'éditeur : une fiche
 * dont le champ en diffère a été modifiée dans Atlas, et ce champ n'est plus mis à jour.
 */
@Entity
@Table(name = "integration_contact_link")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ContactLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private Long connectionId;

    @Column(name = "external_id", nullable = false, updatable = false, length = 512)
    private String externalId;

    @Column(name = "contact_id", nullable = false)
    private Long contactId;

    /** Fiche créée par l'import (et non une fiche déjà connue, complétée). */
    @Column(name = "created_contact", nullable = false)
    private boolean createdContact;

    @Column(name = "synced_phone", length = 50)
    private String syncedPhone;

    @Column(name = "synced_email", length = 255)
    private String syncedEmail;

    @Column(name = "external_updated_at")
    private LocalDateTime externalUpdatedAt;

    @Column(name = "removed_at")
    private LocalDateTime removedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    protected ContactLink() {}

    public ContactLink(
            String orgId,
            Long connectionId,
            String externalId,
            Long contactId,
            boolean createdContact) {
        this.orgId = orgId;
        this.connectionId = connectionId;
        this.externalId = externalId;
        this.contactId = contactId;
        this.createdContact = createdContact;
    }

    public Long getId() {
        return id;
    }

    public String getOrgId() {
        return orgId;
    }

    public Long getConnectionId() {
        return connectionId;
    }

    public String getExternalId() {
        return externalId;
    }

    public Long getContactId() {
        return contactId;
    }

    public boolean isCreatedContact() {
        return createdContact;
    }

    public String getSyncedPhone() {
        return syncedPhone;
    }

    public String getSyncedEmail() {
        return syncedEmail;
    }

    public LocalDateTime getExternalUpdatedAt() {
        return externalUpdatedAt;
    }

    public LocalDateTime getRemovedAt() {
        return removedAt;
    }

    public void synced(String phone, String email, LocalDateTime externalUpdatedAt) {
        this.syncedPhone = phone;
        this.syncedEmail = email;
        if (externalUpdatedAt != null) {
            this.externalUpdatedAt = externalUpdatedAt;
        }
        this.removedAt = null;
        this.updatedAt = LocalDateTime.now();
    }

    public void removed(LocalDateTime when) {
        this.removedAt = when;
        this.updatedAt = LocalDateTime.now();
    }
}
