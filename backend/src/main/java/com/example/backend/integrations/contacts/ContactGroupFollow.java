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
 * Groupe importé et suivi (SF-18, EX-CTC-006) : un nouveau contact du groupe chez l'éditeur est
 * proposé à l'import, jamais importé d'office.
 */
@Entity
@Table(name = "integration_contact_group")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ContactGroupFollow {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "connection_id", nullable = false, updatable = false)
    private Long connectionId;

    @Column(name = "external_id", nullable = false, updatable = false, length = 512)
    private String externalId;

    @Column(name = "name", length = 255)
    private String name;

    @Column(name = "followed_by")
    private String followedBy;

    @Column(name = "last_notified_at")
    private LocalDateTime lastNotifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected ContactGroupFollow() {}

    public ContactGroupFollow(
            String orgId, Long connectionId, String externalId, String name, String followedBy) {
        this.orgId = orgId;
        this.connectionId = connectionId;
        this.externalId = externalId;
        this.name = name;
        this.followedBy = followedBy;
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

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFollowedBy() {
        return followedBy;
    }

    public LocalDateTime getLastNotifiedAt() {
        return lastNotifiedAt;
    }

    public void setLastNotifiedAt(LocalDateTime lastNotifiedAt) {
        this.lastNotifiedAt = lastNotifiedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
