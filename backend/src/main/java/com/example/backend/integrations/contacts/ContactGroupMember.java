package com.example.backend.integrations.contacts;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Membre d'un groupe suivi, gardé par son seul identifiant chez l'éditeur (R-CTC-01) : ni nom ni
 * coordonnées tant que le membre ne l'a pas importé.
 */
@Entity
@Table(name = "integration_contact_member")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class ContactGroupMember {

    public enum State {
        /** Déjà dans le groupe quand il a été suivi. */
        SEEN,
        /** Arrivé depuis : proposé à l'import. */
        PROPOSED,
        /** Écarté par le membre. */
        DISMISSED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "org_id", nullable = false, updatable = false)
    private String orgId;

    @Column(name = "group_id", nullable = false, updatable = false)
    private Long groupId;

    @Column(name = "external_id", nullable = false, updatable = false, length = 512)
    private String externalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false, length = 20)
    private State state;

    @Column(name = "seen_at", nullable = false, updatable = false)
    private LocalDateTime seenAt = LocalDateTime.now();

    protected ContactGroupMember() {}

    public ContactGroupMember(String orgId, Long groupId, String externalId, State state) {
        this.orgId = orgId;
        this.groupId = groupId;
        this.externalId = externalId;
        this.state = state;
    }

    public Long getGroupId() {
        return groupId;
    }

    public String getExternalId() {
        return externalId;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }
}
