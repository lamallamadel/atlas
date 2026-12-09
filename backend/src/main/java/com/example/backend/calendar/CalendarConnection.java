package com.example.backend.calendar;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Agenda Google ou Outlook d'un membre de l'agence ; jetons chiffrés, jamais renvoyés. */
@Entity
@Table(name = "calendar_connection")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class CalendarConnection extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    @Column(name = "account_email", length = 320)
    private String accountEmail;

    @Column(name = "access_token_encrypted", columnDefinition = "TEXT")
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    private String accessToken;

    @Column(name = "refresh_token_encrypted", columnDefinition = "TEXT")
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    private String refreshToken;

    @Column(name = "token_expires_at")
    private LocalDateTime tokenExpiresAt;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "last_sync_at")
    private LocalDateTime lastSyncAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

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

    public String getAccountEmail() {
        return accountEmail;
    }

    public void setAccountEmail(String v) {
        this.accountEmail = v;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String v) {
        this.accessToken = v;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String v) {
        this.refreshToken = v;
    }

    public LocalDateTime getTokenExpiresAt() {
        return tokenExpiresAt;
    }

    public void setTokenExpiresAt(LocalDateTime v) {
        this.tokenExpiresAt = v;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String v) {
        this.status = v;
    }

    public LocalDateTime getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(LocalDateTime v) {
        this.lastSyncAt = v;
    }

    public String getLastError() {
        return lastError;
    }

    public void setLastError(String v) {
        this.lastError = v;
    }
}
