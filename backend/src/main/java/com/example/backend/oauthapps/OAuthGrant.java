package com.example.backend.oauthapps;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Set;
import org.hibernate.annotations.Filter;

/**
 * Accord donné à une application : par un membre ({@code subject}) ou pour l'agence ({@code
 * subject} nul). Retiré, il ne revient jamais ; un nouvel accord crée une nouvelle ligne.
 */
@Entity
@Table(name = "oauth_grant")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class OAuthGrant extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(length = 255)
    private String subject;

    @Column(nullable = false, length = 255)
    private String scopes;

    @Column(name = "granted_at", nullable = false)
    private LocalDateTime grantedAt;

    @Column(name = "last_used_at")
    private LocalDateTime lastUsedAt;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "revoked_by", length = 255)
    private String revokedBy;

    @Column(name = "revoke_reason", length = 40)
    private String revokeReason;

    public Long getId() {
        return id;
    }

    public Long getAppId() {
        return appId;
    }

    public void setAppId(Long appId) {
        this.appId = appId;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public Set<OAuthScope> scopeSet() {
        return OAuthScope.parse(scopes);
    }

    public void setScopeSet(Set<OAuthScope> scopes) {
        this.scopes = OAuthScope.join(scopes);
    }

    public LocalDateTime getGrantedAt() {
        return grantedAt;
    }

    public void setGrantedAt(LocalDateTime grantedAt) {
        this.grantedAt = grantedAt;
    }

    public LocalDateTime getLastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(LocalDateTime lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public String getRevokedBy() {
        return revokedBy;
    }

    public String getRevokeReason() {
        return revokeReason;
    }

    public boolean isActive() {
        return revokedAt == null;
    }

    public void revoke(LocalDateTime at, String by, String reason) {
        if (revokedAt == null) {
            this.revokedAt = at;
            this.revokedBy = by;
            this.revokeReason = reason;
        }
    }
}
