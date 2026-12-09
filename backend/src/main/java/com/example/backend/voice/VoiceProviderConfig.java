package com.example.backend.voice;

import com.example.backend.entity.BaseEntity;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import org.hibernate.annotations.Filter;

/** Compte Twilio de l'agence et son numéro d'appel ; jeton chiffré, jamais renvoyé. */
@Entity
@Table(name = "voice_provider_config")
@Filter(name = "orgIdFilter", condition = "org_id = :orgId")
public class VoiceProviderConfig extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_sid", nullable = false, length = 64)
    private String accountSid;

    @Column(name = "auth_token_encrypted", nullable = false, columnDefinition = "TEXT")
    @Convert(converter = com.example.backend.util.EncryptedStringConverter.class)
    private String authToken;

    @Column(name = "caller_number", nullable = false, length = 32)
    private String callerNumber;

    @Column(name = "friendly_name")
    private String friendlyName;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    public Long getId() {
        return id;
    }

    public String getAccountSid() {
        return accountSid;
    }

    public void setAccountSid(String v) {
        this.accountSid = v;
    }

    public String getAuthToken() {
        return authToken;
    }

    public void setAuthToken(String v) {
        this.authToken = v;
    }

    public String getCallerNumber() {
        return callerNumber;
    }

    public void setCallerNumber(String v) {
        this.callerNumber = v;
    }

    public String getFriendlyName() {
        return friendlyName;
    }

    public void setFriendlyName(String v) {
        this.friendlyName = v;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean v) {
        this.enabled = v;
    }

    public LocalDateTime getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(LocalDateTime v) {
        this.verifiedAt = v;
    }
}
