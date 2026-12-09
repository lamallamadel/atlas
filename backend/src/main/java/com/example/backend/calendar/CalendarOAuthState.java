package com.example.backend.calendar;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Connexion en cours : empreinte du paramètre « state » envoyé au fournisseur, 10 minutes. */
@Entity
@Table(name = "calendar_oauth_state")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class CalendarOAuthState extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    @Column(name = "state_hash", nullable = false, length = 64)
    private String stateHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    public Long getId() {
        return id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String v) {
        this.userId = v;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String v) {
        this.provider = v;
    }

    public String getStateHash() {
        return stateHash;
    }

    public void setStateHash(String v) {
        this.stateHash = v;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime v) {
        this.expiresAt = v;
    }
}
