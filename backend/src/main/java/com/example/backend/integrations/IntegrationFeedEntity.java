package com.example.backend.integrations;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/**
 * Lien privé de diffusion : flux d'annonces d'une agence pour un portail, ou agenda iCal d'un
 * membre. Le jeton est le seul secret de l'adresse.
 */
@Entity
@Table(name = "integration_feed")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class IntegrationFeedEntity extends BaseEntity {

    public enum Kind {
        MUBAWAB,
        AVITO,
        ICAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private Kind kind;

    /** Membre dont c'est l'agenda (iCal) ; vide pour un flux d'agence. */
    @Column(name = "user_id")
    private String userId;

    @Column(name = "token", nullable = false, length = 64)
    private String token;

    @Column(name = "last_fetched_at")
    private LocalDateTime lastFetchedAt;

    @Column(name = "fetch_count", nullable = false)
    private long fetchCount;

    public Long getId() {
        return id;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public LocalDateTime getLastFetchedAt() {
        return lastFetchedAt;
    }

    public void setLastFetchedAt(LocalDateTime lastFetchedAt) {
        this.lastFetchedAt = lastFetchedAt;
    }

    public long getFetchCount() {
        return fetchCount;
    }

    public void setFetchCount(long fetchCount) {
        this.fetchCount = fetchCount;
    }
}
