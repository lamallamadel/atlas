package com.example.backend.oauthapps;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Application que l'administrateur a permise aux membres de son agence (EX-OAU-009). */
@Entity
@Table(name = "oauth_org_allowed_app")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class OAuthAllowedApp extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "app_id", nullable = false)
    private Long appId;

    @Column(name = "allowed_by", length = 255)
    private String allowedBy;

    @Column(name = "allowed_at", nullable = false)
    private LocalDateTime allowedAt;

    public Long getId() {
        return id;
    }

    public Long getAppId() {
        return appId;
    }

    public void setAppId(Long appId) {
        this.appId = appId;
    }

    public String getAllowedBy() {
        return allowedBy;
    }

    public void setAllowedBy(String allowedBy) {
        this.allowedBy = allowedBy;
    }

    public LocalDateTime getAllowedAt() {
        return allowedAt;
    }

    public void setAllowedAt(LocalDateTime allowedAt) {
        this.allowedAt = allowedAt;
    }
}
