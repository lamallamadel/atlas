package com.example.backend.dto;

import com.example.backend.entity.enums.ConsentementChannel;
import com.example.backend.entity.enums.ConsentementStatus;
import com.example.backend.entity.enums.ConsentementType;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.Map;

public class ConsentementCreateRequest {

    /** Dossier où l'accord est donné ; sans dossier, {@code contactId} est obligatoire. */
    private Long dossierId;

    private Long contactId;

    @NotNull(message = "Channel is required")
    private ConsentementChannel channel;

    @NotNull(message = "Consent type is required")
    private ConsentementType consentType;

    @NotNull(message = "Status is required")
    private ConsentementStatus status;

    private LocalDateTime expiresAt;

    private Map<String, Object> meta;

    public ConsentementCreateRequest() {}

    public Long getContactId() {
        return contactId;
    }

    public void setContactId(Long contactId) {
        this.contactId = contactId;
    }

    public Long getDossierId() {
        return dossierId;
    }

    public void setDossierId(Long dossierId) {
        this.dossierId = dossierId;
    }

    public ConsentementChannel getChannel() {
        return channel;
    }

    public void setChannel(ConsentementChannel channel) {
        this.channel = channel;
    }

    public ConsentementType getConsentType() {
        return consentType;
    }

    public void setConsentType(ConsentementType consentType) {
        this.consentType = consentType;
    }

    public ConsentementStatus getStatus() {
        return status;
    }

    public void setStatus(ConsentementStatus status) {
        this.status = status;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Map<String, Object> getMeta() {
        return meta;
    }

    public void setMeta(Map<String, Object> meta) {
        this.meta = meta;
    }
}
